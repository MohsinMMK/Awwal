import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, test } from 'node:test';

const PORT = 3321;
const BASE_URL = `http://127.0.0.1:${PORT}`;
const BRIDGE_KEY = 'bridge-persist-key';
let dataDir;
let dataFile;
let server;

const waitForServer = async () => {
  const deadline = Date.now() + 8000;
  while (Date.now() < deadline) {
    try {
      const response = await fetch(`${BASE_URL}/api/agents`);
      if (response.ok) return;
    } catch (_) {}
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  throw new Error('Gateway did not start in time.');
};

const startServer = async () => {
  server = spawn(process.execPath, ['server.js'], {
    cwd: new URL('..', import.meta.url),
    env: {
      ...process.env,
      PORT: String(PORT),
      AWWAL_GATEWAY_DATA_FILE: dataFile,
      ENABLE_DEV_SEED: 'false',
      ENABLE_MOCK_AGENTS: 'false',
      HERMES_BRIDGE_ENABLED: 'true',
      HERMES_BRIDGE_KEY: BRIDGE_KEY,
      HERMES_UPSTREAM_URL: 'http://127.0.0.1:1',
      HERMES_UPSTREAM_KEY: 'unused',
      HERMES_RPC_URL: 'ws://127.0.0.1:1/api/ws',
      HERMES_RPC_TOKEN: 'unused-rpc-token',
      ENABLE_BRIDGE_SEED: 'true',
      PUBLIC_GATEWAY_BASE_URL: BASE_URL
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
  dataDir = await mkdtemp(join(tmpdir(), 'awwal-agent-persist-'));
  dataFile = join(dataDir, 'gateway-store.json');
  await startServer();
});

after(async () => {
  await stopServer();
  await rm(dataDir, { recursive: true, force: true });
});

test('bridge seed registers hermes agent', async () => {
  const response = await fetch(`${BASE_URL}/api/agents`);
  const payload = await response.json();
  assert.ok(payload.agents.some((agent) => agent.agentId === 'hermes'));
});

test('connected agents survive gateway restart', async () => {
  await stopServer();
  server = null;
  await startServer();
  const response = await fetch(`${BASE_URL}/api/agents`);
  const payload = await response.json();
  assert.ok(payload.agents.some((agent) => agent.agentId === 'hermes'));
  const store = JSON.parse(readFileSync(dataFile, 'utf8'));
  assert.ok(Array.isArray(store.connectedAgents));
  assert.ok(store.connectedAgents.some((agent) => agent.agentId === 'hermes'));
});
