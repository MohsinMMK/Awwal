import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { rmSync } from 'node:fs';
import { after, before, test } from 'node:test';

const PORT = 3319;
const BASE_URL = `http://127.0.0.1:${PORT}`;
const API_KEY = 'chat-stream-test-key';
const DATA_FILE = '/tmp/awwal-chat-stream-test-store.json';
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
  rmSync(DATA_FILE, { force: true });
  server = spawn(process.execPath, ['server.js'], {
    cwd: new URL('..', import.meta.url),
    env: {
      ...process.env,
      PORT: String(PORT),
      NODE_ENV: 'development',
      ENABLE_MOCK_AGENTS: 'true',
      ENABLE_DEV_SEED: 'true',
      GATEWAY_API_KEY: API_KEY,
      AWWAL_MAX_ATTACHMENT_BYTES: '64',
      AWWAL_GATEWAY_DATA_FILE: DATA_FILE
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

test('chat request creates requestId and stream consumes stored prompt', async () => {
  const createResponse = await fetch(`${BASE_URL}/api/chat/requests`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      agentId: 'hermes',
      sessionId: 'request-test',
      prompt: 'hi from request id',
      attachments: [
        {
          id: 'image-1',
          displayName: 'whiteboard.jpg',
          mimeType: 'image/jpeg',
          kind: 'image',
          dataBase64: Buffer.from('small-image').toString('base64')
        }
      ]
    })
  });
  assert.equal(createResponse.status, 201);
  const created = await createResponse.json();
  assert.match(created.requestId, /^chatreq_/);
  assert.equal(created.attachmentCount, 1);

  const streamResponse = await fetch(
    `${BASE_URL}/api/chat/stream?requestId=${encodeURIComponent(created.requestId)}`,
    { headers: { Authorization: `Bearer ${API_KEY}` } }
  );
  assert.equal(streamResponse.status, 200);
  const frames = await parseSseFrames(streamResponse);
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && /Hermes/i.test(frame.payload.text)));
});

test('chat request rejects attachments over configured size', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/requests`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      agentId: 'hermes',
      prompt: 'analyze this image',
      attachments: [
        {
          id: 'large-1',
          displayName: 'large.jpg',
          mimeType: 'image/jpeg',
          kind: 'image',
          dataBase64: Buffer.alloc(80, 1).toString('base64')
        }
      ]
    })
  });
  assert.equal(response.status, 413);
  const body = await response.json();
  assert.match(body.error, /too large/i);
});

test('chat request computes upload size from bytes instead of trusting metadata', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/requests`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      agentId: 'hermes',
      prompt: 'analyze this image',
      attachments: [
        {
          id: 'forged-large-1',
          displayName: 'forged-large.jpg',
          mimeType: 'image/jpeg',
          kind: 'image',
          sizeBytes: 1,
          dataBase64: Buffer.alloc(80, 1).toString('base64')
        }
      ]
    })
  });
  assert.equal(response.status, 413);
  const body = await response.json();
  assert.match(body.error, /too large/i);
});

test('chat request rejects malformed base64 attachment data', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/requests`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      agentId: 'hermes',
      prompt: 'analyze this image',
      attachments: [
        {
          id: 'invalid-data-1',
          displayName: 'invalid.jpg',
          mimeType: 'image/jpeg',
          kind: 'image',
          sizeBytes: 1,
          dataBase64: '!!!!'
        }
      ]
    })
  });
  assert.equal(response.status, 400);
  const body = await response.json();
  assert.match(body.error, /invalid upload data/i);
});

test('chat request rejects unsupported attachment capability', async () => {
  const response = await fetch(`${BASE_URL}/api/chat/requests`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${API_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      agentId: 'openclaw',
      prompt: 'transcribe this',
      attachments: [
        {
          id: 'voice-1',
          displayName: 'voice.m4a',
          mimeType: 'audio/mp4',
          kind: 'audio',
          dataBase64: Buffer.from('audio').toString('base64')
        }
      ]
    })
  });
  assert.equal(response.status, 400);
  const body = await response.json();
  assert.match(body.error, /does not support audio/i);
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
      action: 'summarize_email',
      payload: { sender: 'Test Sender', subject: 'Test Subject' }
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
      action: 'summarize_email',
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
    body: JSON.stringify({ action: 'summarize_email', payload: {} })
  });
  assert.equal(response.status, 401);
});
