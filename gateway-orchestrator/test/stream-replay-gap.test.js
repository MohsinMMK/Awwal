import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import crypto from 'node:crypto';
import { after, before, test } from 'node:test';

// A gateway with a 2-frame replay buffer: any run longer than that loses its oldest frames,
// so a replay "from the start" is impossible and must answer 204 gap (spec T1 §1.6).
const PORT = 3334;
const BASE_URL = `http://127.0.0.1:${PORT}`;
const API_KEY = 'stream-replay-gap-test-key';
const operator = { Authorization: `Bearer ${API_KEY}` };
const mockAgent = { Authorization: 'Bearer dev-hermes-key' };
let server;

const waitForServer = async () => {
  const deadline = Date.now() + 8000;
  while (Date.now() < deadline) {
    try {
      const response = await fetch(`${BASE_URL}/healthz`);
      if (response.ok) return;
    } catch (_) {
      // Retry until the spawned gateway is listening.
    }
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  throw new Error('Stream-replay-gap test gateway did not start in time.');
};

before(async () => {
  server = spawn(process.execPath, ['server.js'], {
    cwd: new URL('..', import.meta.url),
    env: {
      ...process.env,
      PORT: String(PORT),
      NODE_ENV: 'development',
      ENABLE_MOCK_AGENTS: 'true',
      ENABLE_DEV_SEED: 'true',
      GATEWAY_API_KEY: API_KEY,
      AWWAL_GATEWAY_DATA_FILE: `/tmp/awwal-stream-replay-gap-${process.pid}.json`,
      AWWAL_STREAM_REPLAY_MAX_FRAMES: '2'
    },
    stdio: ['ignore', 'pipe', 'pipe']
  });
  await waitForServer();
});

after(async () => {
  if (!server) return;
  const stopped = new Promise((resolve) => server.once('exit', resolve));
  server.kill();
  await stopped;
});

const postStream = (body, headers = {}) => fetch(`${BASE_URL}/api/chat/stream`, {
  method: 'POST',
  headers: { ...operator, 'Content-Type': 'application/json', Accept: 'text/event-stream', ...headers },
  body: JSON.stringify(body)
});

const streamRequests = async () => (await (await fetch(`${BASE_URL}/api/mock-agents/hermes/_stats`, { headers: mockAgent })).json()).streamRequests;

test('a clientRequestId retry without Last-Event-ID answers 204 gap once the oldest frames were dropped', async () => {
  const body = { prompt: 'please slow stream now', agentId: 'hermes', sessionId: 'gap-1', clientRequestId: crypto.randomUUID() };
  const first = await postStream(body);
  assert.equal(first.status, 200);
  const raw = await first.text();
  const ids = [...raw.matchAll(/^id: (.+)$/gm)].map((match) => match[1]);
  assert.ok(ids.length > 2, `the run produced more frames (${ids.length}) than the 2-frame buffer`);
  const before = await streamRequests();

  const retry = await postStream(body);
  assert.equal(retry.status, 204);
  assert.equal(retry.headers.get('awwal-resume-status'), 'gap');
  assert.equal(await retry.text(), '');
  assert.equal(await streamRequests(), before, 'the retry never re-submits the prompt');

  const resumeFromLast = await postStream(body, { 'Last-Event-ID': ids.at(-1) });
  assert.equal(resumeFromLast.status, 204);
  assert.equal(resumeFromLast.headers.get('awwal-resume-status'), 'complete', 'a cursor at the end is still complete');
});

test('the dev mock stats route needs the mock agent key and exposes only a counter', async () => {
  const anonymous = await fetch(`${BASE_URL}/api/mock-agents/hermes/_stats`);
  assert.equal(anonymous.status, 401);
  const wrongKey = await fetch(`${BASE_URL}/api/mock-agents/hermes/_stats`, { headers: { Authorization: 'Bearer dev-openclaw-key' } });
  assert.equal(wrongKey.status, 401);
  const response = await fetch(`${BASE_URL}/api/mock-agents/hermes/_stats`, { headers: mockAgent });
  assert.equal(response.status, 200);
  const stats = await response.json();
  assert.deepEqual(Object.keys(stats).sort(), ['agentId', 'streamRequests']);
  assert.ok(stats.streamRequests >= 1);
});
