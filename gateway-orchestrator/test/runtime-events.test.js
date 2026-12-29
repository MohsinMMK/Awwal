import assert from 'node:assert/strict';
import { EventEmitter } from 'node:events';
import { test } from 'node:test';
import { normalizeAwwalFrameData, proxyNormalizedAwwalSse, redactSecretKeys, redactSecrets } from '../lib/awwalFrameNormalizer.js';
import { buildManifest, startSseHeartbeat } from '../adapters/awwalAgentContract.js';
import { sanitizeAgent, sanitizeRuntimeCapabilities } from '../lib/helpers.js';

const runtimeCapabilities = {
  streaming: true,
  commands: true,
  actions: true,
  approvals: true,
  sessions: true,
  toolProgress: true,
  tools: true,
  skills: true,
  toolsets: true,
  memory: true,
  sdui: true,
  attachments: { files: true, images: true, vision: true },
  source: 'test'
};

test('normalizer accepts Awwal frames with optional runtime payload fields and redacts secrets', () => {
  const frame = normalizeAwwalFrameData(JSON.stringify({
    type: 'THOUGHT_FRAME',
    timestamp: 'now',
    payload: {
      state: 'RUNNING',
      activity: 'Using tool',
      category: 'tool',
      runId: 'run-1',
      eventId: 'evt-1',
      toolName: 'web_search',
      metadata: { apiKey: 'secret-value', safe: 'ok' }
    }
  }));

  assert.equal(frame.type, 'THOUGHT_FRAME');
  assert.equal(frame.payload.metadata.apiKey, '[redacted]');
  assert.equal(frame.payload.metadata.safe, 'ok');
});

test('normalizer accepts JSON event field frame shape', () => {
  const frame = normalizeAwwalFrameData(JSON.stringify({
    event: 'TEXT_FRAME',
    payload: { text: 'Hello from event field' }
  }));

  assert.equal(frame.type, 'TEXT_FRAME');
  assert.equal(frame.payload.text, 'Hello from event field');
});

test('normalizer accepts named SSE event payload shape', () => {
  const frame = normalizeAwwalFrameData(JSON.stringify({ text: 'Hello' }), 'TEXT_FRAME');

  assert.equal(frame.type, 'TEXT_FRAME');
  assert.equal(frame.payload.text, 'Hello');
});

test('normalizer rejects malformed frames instead of forwarding raw data', () => {
  assert.throws(
    () => normalizeAwwalFrameData(JSON.stringify({ type: 'TEXT_FRAME', payload: { token: 'no text' } })),
    /payload.text/
  );
});

test('proxy normalizer emits safe malformed frames and suppresses unsafe raw data', async () => {
  const unsafe = 'data: {"type":"api_key_SECRET_VALUE","payload":{"apiKey":"secret-value","token":"raw-token"}}\n\n';
  const encoded = new TextEncoder().encode(unsafe);
  const responseBody = new ReadableStream({
    start(controller) {
      controller.enqueue(encoded);
      controller.close();
    }
  });
  const writes = [];
  const res = { write: (chunk) => writes.push(String(chunk)) };

  await proxyNormalizedAwwalSse({ responseBody, res, connector: 'test-agent' });

  const output = writes.join('');
  assert.match(output, /THOUGHT_FRAME/);
  assert.match(output, /TEXT_FRAME/);
  assert.match(output, /malformed stream frame/i);
  assert.doesNotMatch(output, /secret-value/);
  assert.doesNotMatch(output, /raw-token/);
});

test('manifest and sanitized agents preserve rich runtime capabilities', () => {
  const manifest = buildManifest({
    agentId: 'hermes',
    name: 'Hermes',
    type: 'hermes',
    description: 'Test',
    capabilities: ['chat', 'tools'],
    runtimeCapabilities,
    commands: []
  });
  const agent = sanitizeAgent({
    ...manifest,
    endpoint: 'http://agent.example',
    status: 'connected',
    validatedAt: 'now'
  });

  assert.equal(manifest.runtimeCapabilities.skills, true);
  assert.equal(agent.runtimeCapabilities.attachments.vision, true);
});

test('runtime capability sanitizer keeps known fields only', () => {
  const sanitized = sanitizeRuntimeCapabilities({
    streaming: true,
    unknown: true,
    attachments: { files: true, secretToken: 'x' },
    source: 'live-hermes'
  });

  assert.equal(sanitized.streaming, true);
  assert.equal(sanitized.unknown, undefined);
  assert.equal(sanitized.attachments.files, true);
  assert.equal(sanitized.attachments.secretToken, undefined);
});

test('redactSecrets recursively redacts secret-like keys', () => {
  const redacted = redactSecrets({ nested: { authorization: 'Bearer abc', value: 'visible' } });

  assert.equal(redacted.nested.authorization, '[redacted]');
  assert.equal(redacted.nested.value, 'visible');
});

test('redactSecretKeys masks secrets without dropping history messages or long text', () => {
  const messages = Array.from({ length: 200 }, (_, index) => ({ id: `m${index}`, text: 'x'.repeat(9_000), apiKey: 'k' }));
  const page = redactSecretKeys({ messages, nextOffset: 200 });
  assert.equal(page.messages.length, 200);
  assert.equal(page.messages[199].text.length, 9_000);
  assert.equal(page.messages[0].apiKey, '[redacted]');
});

test('SSE heartbeat flushes immediately and stops when the response finishes', async () => {
  class FakeResponse extends EventEmitter {
    constructor() {
      super();
      this.writableEnded = false;
      this.destroyed = false;
      this.flushed = false;
      this.writes = [];
    }
    flushHeaders() { this.flushed = true; }
    write(value) { this.writes.push(String(value)); }
  }

  const response = new FakeResponse();
  startSseHeartbeat(response, 5);
  await new Promise((resolve) => setTimeout(resolve, 18));
  assert.equal(response.flushed, true);
  assert.ok(response.writes.some((item) => item === ': keepalive\n\n'));

  response.writableEnded = true;
  response.emit('finish');
  const writesAfterFinish = response.writes.length;
  await new Promise((resolve) => setTimeout(resolve, 12));
  assert.equal(response.writes.length, writesAfterFinish);
});

test('proxy cancels idle upstream and releases its reader on downstream close', async () => {
  let cancelled = false;
  const responseBody = new ReadableStream({ cancel() { cancelled = true; } });
  const res = new EventEmitter();
  res.write = () => assert.fail('disconnected stream must not write');
  const proxy = proxyNormalizedAwwalSse({ responseBody, res });
  res.destroyed = true;
  res.emit('close');
  await proxy;
  assert.equal(cancelled, true);
  assert.equal(responseBody.locked, false);
  assert.equal(res.listenerCount('close'), 0);
});
