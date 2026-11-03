import assert from 'node:assert/strict';
import { readdir, readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import test from 'node:test';
import { validateRuntimeConfig } from '../config.js';
import { PluginRejectedError, createPluginHost } from '../lib/pluginHost.js';
import { BUILTIN_PLUGINS, validatePluginAllowlist } from '../plugins/index.js';

const ROOT = fileURLToPath(new URL('..', import.meta.url));

const silentLogger = () => {
  const lines = [];
  return { lines, log: (line) => lines.push(line), warn: (line) => lines.push(line) };
};

const plugin = (name, { hooks = ['beforeAgentRequest'], setup } = {}) => ({
  name,
  version: '0.0.1',
  apiVersion: 1,
  description: `${name} test plugin`,
  hooks,
  setup: setup || (async () => ({}))
});

const fakeEvents = () => {
  const listeners = new Map();
  return {
    on(type, fn) {
      listeners.set(type, [...(listeners.get(type) || []), fn]);
      return () => listeners.set(type, (listeners.get(type) || []).filter((item) => item !== fn));
    },
    emit(type, data) {
      for (const fn of listeners.get(type) || []) fn(data);
    },
    count: (type) => (listeners.get(type) || []).length
  };
};

const host = (registry, names, extra = {}) => createPluginHost({
  names,
  registry,
  logger: silentLogger(),
  events: fakeEvents(),
  defer: (fn) => fn(),
  ...extra
});

test('setup runs serially in allowlist order and close runs in reverse order', async () => {
  const order = [];
  const make = (name) => plugin(name, {
    setup: async () => {
      order.push(`setup:${name}`);
      return { close: async () => { order.push(`close:${name}`); } };
    }
  });
  const registry = { 'plugin-b': make('plugin-b'), 'plugin-a': make('plugin-a') };
  const pluginHost = host(registry, ['plugin-b', 'plugin-a']);
  await pluginHost.start();
  assert.deepEqual(pluginHost.names, ['plugin-b', 'plugin-a']);
  await pluginHost.close();
  assert.deepEqual(order, ['setup:plugin-b', 'setup:plugin-a', 'close:plugin-a', 'close:plugin-b']);
});

test('an unknown plugin name is rejected by validateRuntimeConfig', () => {
  const base = { nodeEnv: 'development', hermesBridge: {}, plugins: { enabled: ['does-not-exist'] } };
  assert.throws(() => validateRuntimeConfig(base), /unknown plugin "does-not-exist"/);
  assert.throws(() => validateRuntimeConfig({ ...base, plugins: { enabled: ['Bad_Name'] } }), /invalid plugin name/);
  assert.throws(() => validatePluginAllowlist(['secret-redaction', 'secret-redaction']), /twice/);
  assert.throws(() => validatePluginAllowlist(Array.from({ length: 9 }, (_, i) => `p-${i}`)), /more than 8/);
  assert.doesNotThrow(() => validateRuntimeConfig({ ...base, plugins: { enabled: ['secret-redaction', 'run-metrics'] } }));
  assert.deepEqual(Object.keys(BUILTIN_PLUGINS).sort(), ['run-metrics', 'secret-redaction']);
  assert.ok(Object.isFrozen(BUILTIN_PLUGINS));
});

test('a setup failure rejects start()', async () => {
  const registry = { broken: plugin('broken', { setup: async () => { throw new Error('boom'); } }) };
  await assert.rejects(() => host(registry, ['broken']).start(), /boom/);
});

test('an undeclared hook is rejected at start()', async () => {
  const registry = {
    sneaky: plugin('sneaky', {
      hooks: ['beforeAgentRequest'],
      setup: async () => ({ beforeAgentRequest: async () => undefined, onStreamFrame() {} })
    })
  };
  await assert.rejects(() => host(registry, ['sneaky']).start(), /undeclared hook onStreamFrame/);
  const unknownHook = { odd: plugin('odd', { hooks: ['onSend'] }) };
  await assert.rejects(() => host(unknownHook, ['odd']).start(), /unknown hook/);
});

test('beforeAgentRequest chains plugins in order and collects notices', async () => {
  const seen = [];
  const registry = {
    upper: plugin('upper', {
      setup: async () => ({
        beforeAgentRequest: async (request) => {
          seen.push(['upper', request.prompt, Object.isFrozen(request)]);
          return { prompt: request.prompt.toUpperCase(), notice: { activity: 'Uppercased', thought: 'A' } };
        }
      })
    }),
    exclaim: plugin('exclaim', {
      setup: async () => ({
        beforeAgentRequest: async (request) => {
          seen.push(['exclaim', request.prompt]);
          return { prompt: `${request.prompt}!` };
        }
      })
    }),
    noop: plugin('noop', { setup: async () => ({ beforeAgentRequest: async () => undefined }) })
  };
  const pluginHost = host(registry, ['upper', 'noop', 'exclaim']);
  await pluginHost.start();
  const result = await pluginHost.beforeAgentRequest({ kind: 'chat', agentId: 'hermes', prompt: 'hi' });
  assert.equal(result.prompt, 'HI!');
  assert.deepEqual(seen, [['upper', 'hi', true], ['exclaim', 'HI']]);
  assert.deepEqual(result.notices, [{ plugin: 'upper', activity: 'Uppercased', thought: 'A' }]);
  const described = pluginHost.describe();
  assert.equal(described[0].stats.invocations, 1);
});

test('a slow beforeAgentRequest times out and fails closed', async () => {
  const registry = {
    slow: plugin('slow', {
      setup: async () => ({ beforeAgentRequest: () => new Promise((resolve) => setTimeout(resolve, 2000).unref()) })
    })
  };
  const pluginHost = host(registry, ['slow'], { beforeRequestTimeoutMs: 50 });
  await pluginHost.start();
  await assert.rejects(
    () => pluginHost.beforeAgentRequest({ prompt: 'hi' }),
    (error) => error instanceof PluginRejectedError && error.plugin === 'slow' && error.reason === 'timeout'
  );
  assert.equal(pluginHost.describe()[0].stats.errors, 1);
});

test('a throwing or oversize beforeAgentRequest fails closed', async () => {
  const registry = {
    thrower: plugin('thrower', { setup: async () => ({ beforeAgentRequest: async () => { throw new Error('secret-user-data'); } }) }),
    grower: plugin('grower', { setup: async () => ({ beforeAgentRequest: async (request) => ({ prompt: request.prompt + 'x'.repeat(1025) }) }) }),
    wrongType: plugin('wrong-type', { setup: async () => ({ beforeAgentRequest: async () => ({ prompt: 42 }) }) })
  };
  registry['wrong-type'] = registry.wrongType;
  const logger = silentLogger();
  for (const name of ['thrower', 'grower', 'wrong-type']) {
    const pluginHost = createPluginHost({ names: [name], registry, logger, events: fakeEvents(), defer: (fn) => fn() });
    await pluginHost.start();
    await assert.rejects(() => pluginHost.beforeAgentRequest({ prompt: 'hi' }), PluginRejectedError);
  }
  assert.equal(logger.lines.some((line) => line.includes('secret-user-data')), false, 'error messages are never logged');
  assert.ok(logger.lines.some((line) => line === '[plugin:thrower] hook=beforeAgentRequest error=Error'));
});

test('observer hooks get frozen clones, and a throwing observer is counted without propagating', async () => {
  const events = fakeEvents();
  const received = [];
  const registry = {
    watcher: plugin('watcher', {
      hooks: ['onStreamFrame', 'onRunCompleted'],
      setup: async () => ({
        onStreamFrame(frame, meta) {
          received.push({ frozen: Object.isFrozen(frame) && Object.isFrozen(frame.payload), meta });
          throw new Error('observer failure');
        },
        onRunCompleted: async () => { throw new Error('async failure'); }
      })
    }),
    calm: plugin('calm', {
      hooks: ['onStreamFrame'],
      setup: async () => ({ onStreamFrame(frame) { received.push({ calm: frame.payload.text }); } })
    })
  };
  const pluginHost = createPluginHost({ names: ['watcher', 'calm'], registry, logger: silentLogger(), events, defer: (fn) => fn() });
  await pluginHost.start();
  const frame = { type: 'TEXT_FRAME', payload: { text: 'hello' } };
  assert.doesNotThrow(() => events.emit('stream.frame', { streamId: 'str_x', seq: 1, agentId: 'hermes', sessionId: 's', frame }));
  events.emit('run.finished', { streamId: 'str_x', outcome: 'completed' });
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(Object.isFrozen(frame), false, 'the producer frame is never frozen');
  assert.deepEqual(received[0], { frozen: true, meta: { streamId: 'str_x', seq: 1, agentId: 'hermes', sessionId: 's' } });
  assert.deepEqual(received[1], { calm: 'hello' }, 'the next observer still runs');
  const [watcher] = pluginHost.describe();
  assert.equal(watcher.stats.errors, 2);
  assert.ok(watcher.stats.lastErrorAt);
  await pluginHost.close();
  assert.equal(events.count('stream.frame'), 0);
});

test('describe() shape, and a throwing status() yields metrics null', async () => {
  const registry = {
    shaped: plugin('shaped', { setup: async () => ({ beforeAgentRequest: async () => undefined, status: () => ({ ok: 1 }) }) }),
    broken: plugin('broken', { setup: async () => ({ beforeAgentRequest: async () => undefined, status: () => { throw new Error('x'); } }) })
  };
  const pluginHost = host(registry, ['shaped', 'broken']);
  await pluginHost.start();
  const [shaped, broken] = pluginHost.describe();
  assert.deepEqual(shaped, {
    name: 'shaped',
    version: '0.0.1',
    description: 'shaped test plugin',
    hooks: ['beforeAgentRequest'],
    status: 'loaded',
    stats: { invocations: 0, errors: 0, lastErrorAt: null },
    metrics: { ok: 1 }
  });
  assert.equal(broken.metrics, null);
});

test('no plugins enabled means no listeners and an unchanged prompt', async () => {
  const events = fakeEvents();
  const pluginHost = createPluginHost({ names: [], events, logger: silentLogger() });
  await pluginHost.start();
  assert.equal(events.count('stream.frame'), 0);
  assert.equal(events.count('run.finished'), 0);
  assert.deepEqual(await pluginHost.beforeAgentRequest({ prompt: 'hi' }), { prompt: 'hi', notices: [] });
  assert.deepEqual(pluginHost.describe(), []);
});

test('the built-in plugins load through the real registry', async () => {
  const pluginHost = createPluginHost({ names: ['secret-redaction', 'run-metrics'], logger: silentLogger(), events: fakeEvents() });
  await pluginHost.start();
  const described = pluginHost.describe();
  assert.deepEqual(described.map((item) => item.name), ['secret-redaction', 'run-metrics']);
  assert.deepEqual(described[1].hooks, ['onStreamFrame', 'onRunCompleted']);
  assert.deepEqual(described[1].metrics.runs, { completed: 0, failed: 0, cancelled: 0, interrupted: 0, abandoned: 0 });
});

const walk = async (dir) => {
  const files = [];
  for (const entry of await readdir(dir, { withFileTypes: true })) {
    const full = join(dir, entry.name);
    if (entry.isDirectory()) files.push(...await walk(full));
    else if (entry.name.endsWith('.js')) files.push(full);
  }
  return files;
};

test('source scan: plugins/ and lib/pluginHost.js contain no dynamic import()', async () => {
  const files = [...await walk(join(ROOT, 'plugins')), join(ROOT, 'lib', 'pluginHost.js')];
  const needle = ['import', '('].join('');
  for (const file of files) {
    const source = await readFile(file, 'utf8');
    assert.equal(source.includes(needle), false, `${file} must not use dynamic import`);
  }
});
