import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { after, before, test } from 'node:test';

const PORT = 3319;
const BASE_URL = `http://127.0.0.1:${PORT}`;
const API_KEY = 'chat-stream-test-key';
let server;

const waitForServer = async () => {
  const deadline = Date.now() + 8000;
  while (Date.now() < deadline) {
    try {
      const response = await fetch(`${BASE_URL}/api/agents`, {
        headers: { Authorization: `Bearer ${API_KEY}` }
      });
      if (response.ok) return;
    } catch (_) {
      // Retry until the spawned gateway is listening.
    }
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  throw new Error('Chat-stream test gateway did not start in time.');
};

const startServer = async () => {
  server = spawn(process.execPath, ['server.js'], {
    cwd: new URL('..', import.meta.url),
    env: {
      ...process.env,
      PORT: String(PORT),
      NODE_ENV: 'development',
      ENABLE_MOCK_AGENTS: 'true',
      ENABLE_DEV_SEED: 'true',
      GATEWAY_API_KEY: API_KEY,
      AWWAL_GATEWAY_DATA_FILE: '/tmp/awwal-chat-stream-test-store.json',
      AWWAL_ATTACHMENT_MAX_BYTES: '2048'
    },
    stdio: ['ignore', 'pipe', 'pipe']
  });
  await waitForServer();
};

const stopServer = async () => {
  if (!server) return;
  const stopped = new Promise((resolve) => server.once('exit', resolve));
  server.kill();
  await stopped;
  server = null;
};

/** Parse SSE body into an array of frame objects. */
const parseSseFrames = async (response) => {
  const text = await response.text();
  return text
    .split('\n')
    .filter((line) => line.startsWith('data: '))
    .map((line) => JSON.parse(line.slice(6)));
};

before(async () => {
  await startServer();
});

after(async () => {
  await stopServer();
});

// ---------------------------------------------------------------------------
// /api/chat/stream — SSE proxy frame passthrough
// ---------------------------------------------------------------------------

test('chat stream returns TEXT_FRAME greeting for "hi"', async () => {
  const response = await fetch(
    `${BASE_URL}/api/chat/stream?prompt=hi&agentId=hermes`,
    { headers: { Authorization: `Bearer ${API_KEY}` } }
  );
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('content-type'), 'text/event-stream');
  assert.equal(response.headers.get('x-accel-buffering'), 'no');
  assert.notEqual(response.headers.get('access-control-allow-origin'), '*');

  const frames = await parseSseFrames(response);
  assert.ok(frames.length >= 1, 'expected at least one SSE frame');
  const textFrame = frames.find((f) => f.type === 'TEXT_FRAME');
  assert.ok(textFrame, 'expected a TEXT_FRAME');
  assert.ok(textFrame.payload.text, 'TEXT_FRAME payload should have text');
  assert.match(textFrame.payload.text, /Hermes/i);
});

test('chat stream returns UI_FRAME with map_itinerary for "itinerary"', async () => {
  const response = await fetch(
    `${BASE_URL}/api/chat/stream?prompt=itinerary&agentId=hermes`,
    { headers: { Authorization: `Bearer ${API_KEY}` } }
  );
  assert.equal(response.status, 200);

  const frames = await parseSseFrames(response);
  const uiFrame = frames.find((f) => f.type === 'UI_FRAME');
  assert.ok(uiFrame, 'expected a UI_FRAME');
  assert.equal(uiFrame.payload.schema.type, 'map_itinerary');
});

test('chat stream returns THOUGHT_FRAME FAILED for unknown agent', async () => {
  const response = await fetch(
    `${BASE_URL}/api/chat/stream?prompt=hi&agentId=nonexistent-agent`,
    { headers: { Authorization: `Bearer ${API_KEY}` } }
  );
  assert.equal(response.status, 200);

  const frames = await parseSseFrames(response);
  const thoughtFrame = frames.find((f) => f.type === 'THOUGHT_FRAME');
  assert.ok(thoughtFrame, 'expected a THOUGHT_FRAME');
  assert.equal(thoughtFrame.payload.state, 'FAILED');
  assert.match(thoughtFrame.payload.thought, /nonexistent-agent/);
});

test('chat stream requires gateway auth', async () => {
  const unauthorized = await fetch(`${BASE_URL}/api/chat/stream?prompt=hi`);
  assert.equal(unauthorized.status, 401);
});

test('run status requires auth and validates run identifiers', async () => {
  const unauthorized = await fetch(`${BASE_URL}/api/chat/runs/run-123`);
  assert.equal(unauthorized.status, 401);

  const invalid = await fetch(`${BASE_URL}/api/chat/runs/not%20valid`, {
    headers: { Authorization: `Bearer ${API_KEY}` }
  });
  assert.equal(invalid.status, 400);

  const unknownAgent = await fetch(`${BASE_URL}/api/chat/runs/run-123?agentId=missing`, {
    headers: { Authorization: `Bearer ${API_KEY}` }
  });
  assert.equal(unknownAgent.status, 404);
});

test('attachment upload requires auth and rejects unsupported agent capabilities', async () => {
  const unauthorized = await fetch(`${BASE_URL}/api/chat/attachments?agentId=hermes&sessionId=default&clientAttachmentId=local-1&displayName=receipt.jpg`, {
    method: 'POST',
    headers: { 'Content-Type': 'image/jpeg' },
    body: 'fake-image'
  });
  assert.equal(unauthorized.status, 401);

  const response = await fetch(`${BASE_URL}/api/chat/attachments?agentId=hermes&sessionId=default&clientAttachmentId=local-1&displayName=receipt.jpg`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'image/jpeg'
    },
    body: 'fake-image'
  });
  assert.equal(response.status, 415);
  const body = await response.json();
  assert.equal(body.success, false);
  assert.match(body.error, /attachment support/i);
});

test('post chat stream streams text-only prompts sent as a JSON body (Android client path)', async () => {
  const longPrompt = `hi ${'x'.repeat(20_000)}`;
  const response = await fetch(`${BASE_URL}/api/chat/stream`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({ agentId: 'hermes', sessionId: 'default', prompt: longPrompt })
  });
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('content-type'), 'text/event-stream');
  const frames = await parseSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && frame.payload.text));
});

test('post chat stream rejects expired attachment references without pretending success', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/stream`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({ agentId: 'hermes', sessionId: 'default', prompt: 'read file', attachments: ['att_missing'] })
  });
  assert.equal(response.status, 200);
  const frames = await parseSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.state === 'FAILED'));
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && /missing|expired/i.test(frame.payload.text)));
});

// ---------------------------------------------------------------------------
// /api/chat/action — SDUI action routing
// ---------------------------------------------------------------------------

test('chat action proxies to mock agent and returns success', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/action`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      agentId: 'hermes',
      action: 'mock_test_action',
      payload: { fixture: 'test' }
    })
  });
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.success, true);
  assert.ok(body.text, 'action response should have text');
});

test('chat action returns 404 for unknown agent', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/action`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      agentId: 'nonexistent-agent',
      action: 'mock_test_action',
      payload: {}
    })
  });
  assert.equal(response.status, 404);
  const body = await response.json();
  assert.equal(body.success, false);
  assert.ok(body.error, '404 should have an error message');
});

test('chat action requires gateway auth', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/action`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ action: 'mock_test_action', payload: {} })
  });
  assert.equal(response.status, 401);
});

test('unknown API routes return a stable JSON error with a request id', async () => {
  const response = await fetch(`${BASE_URL}/api/not-a-route`, { headers: { Authorization: `Bearer ${API_KEY}` } });
  assert.equal(response.status, 404);
  const body = await response.json();
  assert.equal(body.code, 'ROUTE_NOT_FOUND');
  assert.equal(body.requestId, response.headers.get('x-request-id'));
});

test('malformed JSON returns a stable client error without parser details', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/action`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: '{"action":'
  });
  assert.equal(response.status, 400);
  const body = await response.json();
  assert.equal(body.code, 'INVALID_JSON');
  assert.equal(body.requestId, response.headers.get('x-request-id'));
  assert.doesNotMatch(body.error, /syntax|position|token/i);
});

test('oversized JSON bodies return 413 instead of an internal error', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/action`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({ action: 'mock_test_action', payload: { blob: 'x'.repeat(1024 * 1024 + 16) } })
  });
  assert.equal(response.status, 413);
  const body = await response.json();
  assert.equal(body.code, 'PAYLOAD_TOO_LARGE');
  assert.equal(body.requestId, response.headers.get('x-request-id'));
});

test('oversized attachment uploads receive a readable 413 response', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/attachments?agentId=hermes&sessionId=default&clientAttachmentId=local-big&displayName=big.jpg`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'image/jpeg'
    },
    body: Buffer.alloc(4096, 1)
  });
  assert.equal(response.status, 413);
  const body = await response.json();
  assert.equal(body.success, false);
  assert.match(body.error, /size limit/i);
});

test('mock agents report rewind as unsupported through the phone route', async () => {
  const response = await fetch(`${BASE_URL}/api/agents/hermes/sessions/default/rewind`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${API_KEY}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ turns: 1, expectedLastUserMessageId: 'hermes_abc', clientRequestId: 'rw_0123456789' })
  });
  assert.equal(response.status, 501);
  const body = await response.json();
  assert.equal(body.success, false);
  assert.equal(body.code, 'REWIND_UNSUPPORTED');

  const capabilities = await fetch(`${BASE_URL}/api/agents/hermes/capabilities`, {
    headers: { Authorization: `Bearer ${API_KEY}` }
  });
  assert.equal((await capabilities.json()).runtimeCapabilities.rewind, false);
});
