import { BUILTIN_PLUGINS } from '../plugins/index.js';
import { onGatewayEvent } from './gatewayEvents.js';

// In-process plugin host (apiVersion 1). Lifecycle follows Fastify's documented model:
// setup runs serially in allowlist order (onReady), close runs in reverse order (onClose),
// and the pre-request hook is chained in registration order like Express middleware.
// `beforeAgentRequest` fails CLOSED on purpose (a security-policy hook), which is a
// deliberate deviation from Hermes' fail-open `pre_llm_call`.

export const PLUGIN_API_VERSION = 1;
export const PLUGIN_HOOKS = Object.freeze(['beforeAgentRequest', 'onStreamFrame', 'onRunCompleted']);
const HOOK_SET = new Set(PLUGIN_HOOKS);
const BEFORE_REQUEST_TIMEOUT_MS = 500;
const CLOSE_TIMEOUT_MS = 2_000;
const MAX_PROMPT_GROWTH_BYTES = 1024;
const MAX_METRICS_BYTES = 4096;

export class PluginRejectedError extends Error {
  constructor(pluginName, reason = 'rejected') {
    super(`Plugin ${pluginName} rejected the request (${reason}).`);
    this.name = 'PluginRejectedError';
    this.plugin = pluginName;
    this.reason = reason;
    this.code = 'PLUGIN_REJECTED';
  }
}

export const deepFreeze = (value) => {
  if (value && typeof value === 'object' && !Object.isFrozen(value)) {
    Object.freeze(value);
    for (const item of Object.values(value)) deepFreeze(item);
  }
  return value;
};

const frozenClone = (value) => deepFreeze(structuredClone(value));

const sanitizeLogText = (value) => String(value ?? '')
  .replace(/[\u0000-\u001f\u007f]+/g, ' ')
  .slice(0, 300);

const createPluginLogger = (name, logger) => ({
  info: (message) => logger.log(`[plugin:${name}] ${sanitizeLogText(message)}`),
  warn: (message) => logger.warn(`[plugin:${name}] ${sanitizeLogText(message)}`)
});

// Bounded hook call. A ref'd timer (not the unref'd AbortSignal.timeout) guarantees the race
// settles even when nothing else keeps the event loop alive; the plugin gets the abort signal.
const withTimeout = async (promiseFactory, timeoutMs, reason) => {
  const controller = new AbortController();
  let timer;
  const timeout = new Promise((_, reject) => {
    timer = setTimeout(() => {
      controller.abort(new Error(reason));
      reject(new Error(reason));
    }, timeoutMs);
  });
  try {
    return await Promise.race([Promise.resolve().then(() => promiseFactory(controller.signal)), timeout]);
  } finally {
    clearTimeout(timer);
  }
};

const assertPluginModule = (name, plugin) => {
  if (!plugin || typeof plugin !== 'object') throw new Error(`Plugin ${name} is not a module object.`);
  if (plugin.name !== name) throw new Error(`Plugin ${name} declares a different name.`);
  if (plugin.apiVersion !== PLUGIN_API_VERSION) throw new Error(`Plugin ${name} targets an unsupported apiVersion.`);
  if (typeof plugin.setup !== 'function') throw new Error(`Plugin ${name} has no setup().`);
  if (!Array.isArray(plugin.hooks) || plugin.hooks.some((hook) => !HOOK_SET.has(hook))) {
    throw new Error(`Plugin ${name} declares an unknown hook.`);
  }
};

export function createPluginHost({
  names = [],
  registry = BUILTIN_PLUGINS,
  logger = console,
  events = { on: onGatewayEvent },
  gatewayVersion = 'unknown',
  environment = 'development',
  beforeRequestTimeoutMs = BEFORE_REQUEST_TIMEOUT_MS,
  closeTimeoutMs = CLOSE_TIMEOUT_MS,
  defer = (fn) => setImmediate(fn)
} = {}) {
  const loaded = [];
  const unsubscribers = [];
  let started = false;

  const recordError = (entry, hook, error) => {
    entry.stats.errors += 1;
    entry.stats.lastErrorAt = new Date().toISOString();
    // Never log the message or object: it may contain user data.
    logger.warn(`[plugin:${entry.name}] hook=${hook} error=${error?.name || 'Error'}`);
  };

  const observe = (hook, buildArgs) => {
    const subscribers = loaded.filter((entry) => typeof entry.instance[hook] === 'function');
    if (subscribers.length === 0) return null;
    return (data) => {
      const args = buildArgs(data);
      for (const entry of subscribers) {
        defer(() => {
          entry.stats.invocations += 1;
          try {
            const result = entry.instance[hook](...args);
            if (result && typeof result.then === 'function') {
              result.then(undefined, (error) => recordError(entry, hook, error));
            }
          } catch (error) {
            recordError(entry, hook, error);
          }
        });
      }
    };
  };

  return {
    get names() {
      return loaded.map((entry) => entry.name);
    },

    async start() {
      if (started) return;
      started = true;
      for (const name of names) {
        const plugin = registry[name];
        assertPluginModule(name, plugin);
        const ctx = Object.freeze({
          name,
          logger: createPluginLogger(name, logger),
          gatewayVersion,
          environment
        });
        const instance = await plugin.setup(ctx);
        if (!instance || typeof instance !== 'object') throw new Error(`Plugin ${name} setup() returned no hooks.`);
        for (const hook of PLUGIN_HOOKS) {
          if (typeof instance[hook] === 'function' && !plugin.hooks.includes(hook)) {
            throw new Error(`Plugin ${name} returned undeclared hook ${hook}.`);
          }
        }
        loaded.push({
          name,
          plugin,
          instance,
          hooks: plugin.hooks.filter((hook) => typeof instance[hook] === 'function'),
          stats: { invocations: 0, errors: 0, lastErrorAt: null }
        });
        logger.log(`[plugins] loaded ${name}@${plugin.version}`);
      }
      const onFrame = observe('onStreamFrame', (event) => {
        // One frozen clone per frame, shared by every subscriber.
        const frame = frozenClone(event.frame);
        const meta = Object.freeze({ streamId: event.streamId, seq: event.seq, agentId: event.agentId, sessionId: event.sessionId });
        return [frame, meta];
      });
      if (onFrame) unsubscribers.push(events.on('stream.frame', onFrame));
      const onRun = observe('onRunCompleted', (summary) => [frozenClone(summary)]);
      if (onRun) unsubscribers.push(events.on('run.finished', onRun));
    },

    /**
     * Chains `beforeAgentRequest` in allowlist order. Returns `{ prompt, notices }`.
     * Throws PluginRejectedError on throw, timeout or an invalid return (fail closed).
     */
    async beforeAgentRequest(request) {
      const chain = loaded.filter((entry) => entry.hooks.includes('beforeAgentRequest'));
      const original = String(request?.prompt ?? '');
      if (chain.length === 0) return { prompt: original, notices: [] };
      const maxBytes = Buffer.byteLength(original) + MAX_PROMPT_GROWTH_BYTES;
      let prompt = original;
      const notices = [];
      for (const entry of chain) {
        entry.stats.invocations += 1;
        const frozenRequest = Object.freeze({ ...request, prompt });
        let result;
        try {
          result = await withTimeout(
            (signal) => entry.instance.beforeAgentRequest(frozenRequest, { signal }),
            beforeRequestTimeoutMs,
            'timeout'
          );
        } catch (error) {
          recordError(entry, 'beforeAgentRequest', error?.message === 'timeout' ? { name: 'TimeoutError' } : error);
          throw new PluginRejectedError(entry.name, error?.message === 'timeout' ? 'timeout' : 'error');
        }
        if (result === undefined || result === null) continue;
        if (typeof result !== 'object' || Array.isArray(result)) {
          recordError(entry, 'beforeAgentRequest', { name: 'InvalidReturn' });
          throw new PluginRejectedError(entry.name, 'invalid_return');
        }
        if (result.prompt !== undefined) {
          if (typeof result.prompt !== 'string' || Buffer.byteLength(result.prompt) > maxBytes) {
            recordError(entry, 'beforeAgentRequest', { name: 'InvalidReturn' });
            throw new PluginRejectedError(entry.name, 'invalid_prompt');
          }
          prompt = result.prompt;
        }
        if (result.notice && typeof result.notice === 'object') {
          notices.push({
            plugin: entry.name,
            activity: String(result.notice.activity || 'Gateway plugin').slice(0, 120),
            thought: String(result.notice.thought || '').slice(0, 500)
          });
        }
      }
      return { prompt, notices };
    },

    describe() {
      return loaded.map((entry) => {
        let metrics = null;
        try {
          if (typeof entry.instance.status === 'function') {
            const json = JSON.stringify(entry.instance.status() ?? null);
            metrics = json && Buffer.byteLength(json) <= MAX_METRICS_BYTES ? JSON.parse(json) : null;
          }
        } catch (error) {
          recordError(entry, 'status', error);
          metrics = null;
        }
        return {
          name: entry.name,
          version: entry.plugin.version,
          description: entry.plugin.description,
          hooks: [...entry.hooks],
          status: 'loaded',
          stats: { ...entry.stats },
          metrics
        };
      });
    },

    async close() {
      while (unsubscribers.length) unsubscribers.pop()();
      for (const entry of [...loaded].reverse()) {
        if (typeof entry.instance.close !== 'function') continue;
        try {
          await withTimeout(() => entry.instance.close(), closeTimeoutMs, 'timeout');
        } catch (error) {
          recordError(entry, 'close', error?.message === 'timeout' ? { name: 'TimeoutError' } : error);
        }
      }
      loaded.length = 0;
      started = false;
    }
  };
}

// Singleton used by routes (like `streamRuns`); server.js replaces it at startup.
let activeHost = createPluginHost({ names: [] });

export const getPluginHost = () => activeHost;
export const setPluginHost = (host) => {
  activeHost = host;
  return host;
};
