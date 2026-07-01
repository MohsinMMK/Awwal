import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, test } from 'node:test';

const PORT = 3324;
const BASE_URL = `http://127.0.0.1:${PORT}`;
const API_KEY = 'admin-console-test-key';
let dataDir;
let server;

const waitForServer = async () => {
  const deadline = Date.now() + 8000;
  while (Date.now() < deadline) {
    try {
      const response = await fetch(`${BASE_URL}/admin`);
      if (response.ok) return;
    } catch (_) {
      // Retry until listening.
    }
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  throw new Error('Gateway admin console did not start in time.');
};

before(async () => {
  dataDir = await mkdtemp(join(tmpdir(), 'awwal-admin-console-'));
  server = spawn(process.execPath, ['server.js'], {
    cwd: new URL('..', import.meta.url),
    env: {
      ...process.env,
      PORT: String(PORT),
      NODE_ENV: 'staging',
      ENABLE_MOCK_AGENTS: 'false',
      ENABLE_DEV_SEED: 'false',
      GATEWAY_API_KEY: API_KEY,
      PUBLIC_GATEWAY_BASE_URL: BASE_URL,
      AWWAL_GATEWAY_DATA_FILE: join(dataDir, 'store.json')
    },
    stdio: ['ignore', 'pipe', 'pipe']
  });
  await waitForServer();
});

after(async () => {
  if (server) {
    const stopped = new Promise((resolve) => server.once('exit', resolve));
    server.kill();
    await stopped;
  }
  if (dataDir) await rm(dataDir, { recursive: true, force: true });
});

test('admin console serves no embedded gateway key and security headers', async () => {
  const response = await fetch(`${BASE_URL}/admin`);
  assert.equal(response.status, 200);
  const html = await response.text();

  assert.match(html, /Awwal admin/);
  assert.match(html, /api\/audit\/events/);
  assert.match(html, /sessionStorage/);
  assert.doesNotMatch(html, new RegExp(API_KEY));
  assert.match(response.headers.get('content-security-policy') || '', /frame-ancestors 'none'/);
  assert.equal(response.headers.get('x-content-type-options'), 'nosniff');
});

test('admin console APIs still require bearer auth', async () => {
  const unauth = await fetch(`${BASE_URL}/api/audit/events`);
  assert.equal(unauth.status, 401);

  const authed = await fetch(`${BASE_URL}/api/audit/events`, {
    headers: { Authorization: `Bearer ${API_KEY}` }
  });
  assert.equal(authed.status, 200);
  const payload = await authed.json();
  assert.ok(Array.isArray(payload.events));
});
