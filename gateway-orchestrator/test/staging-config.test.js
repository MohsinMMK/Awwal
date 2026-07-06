import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { after, before, test } from 'node:test';

const PORT = 3318;
const BASE_URL = `http://127.0.0.1:${PORT}`;
const API_KEY = 'staging-test-key';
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
  throw new Error('Staging gateway did not start in time.');
};

const startServer = async () => {
  server = spawn(process.execPath, ['server.js'], {
    cwd: new URL('..', import.meta.url),
    env: {
      ...process.env,
      PORT: String(PORT),
      NODE_ENV: 'staging',
      ENABLE_MOCK_AGENTS: 'false',
      ENABLE_DEV_SEED: 'false',
      GATEWAY_API_KEY: API_KEY,
      AWWAL_GATEWAY_DATA_FILE: '/tmp/awwal-staging-test-store.json'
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

before(async () => {
  await startServer();
});

after(async () => {
  await stopServer();
});

test('staging boots without seeded mock agents', async () => {
  const response = await fetch(`${BASE_URL}/api/agents`, {
    headers: { Authorization: `Bearer ${API_KEY}` }
  });
  assert.equal(response.status, 200);
  const payload = await response.json();
  assert.deepEqual(payload.agents, []);
});

test('staging hides mock-agent routes', async () => {
  const response = await fetch(`${BASE_URL}/api/mock-agents/hermes/manifest`, {
    headers: { Authorization: 'Bearer dev-hermes-key' }
  });
  assert.equal(response.status, 404);
});

test('staging requires gateway auth on chat stream', async () => {
  const unauthorized = await fetch(`${BASE_URL}/api/chat/stream?prompt=hi`);
  assert.equal(unauthorized.status, 401);

  const authorized = await fetch(`${BASE_URL}/api/chat/stream?prompt=hi`, {
    headers: { Authorization: `Bearer ${API_KEY}` }
  });
  assert.equal(authorized.status, 200);
  await authorized.body?.cancel();
});

test('production refuses to start without gateway api key', async () => {
  const child = spawn(process.execPath, ['server.js'], {
    cwd: new URL('..', import.meta.url),
    env: {
      ...process.env,
      PORT: '3319',
      NODE_ENV: 'production',
      GATEWAY_API_KEY: '',
      ENABLE_MOCK_AGENTS: 'false',
      ENABLE_DEV_SEED: 'false',
      AWWAL_GATEWAY_DATA_FILE: '/tmp/awwal-missing-key-test-store.json'
    },
    stdio: ['ignore', 'pipe', 'pipe']
  });

  let stderr = '';
  child.stderr.on('data', (chunk) => {
    stderr += chunk.toString();
  });

  const exitCode = await new Promise((resolve, reject) => {
    const timeout = setTimeout(() => {
      child.kill();
      reject(new Error('Gateway without API key did not exit in time.'));
    }, 5000);
    child.once('exit', (code) => {
      clearTimeout(timeout);
      resolve(code);
    });
  });

  assert.equal(exitCode, 1);
  assert.match(stderr, /GATEWAY_API_KEY must be set/);
});