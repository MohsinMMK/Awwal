import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { mkdtemp, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, test } from 'node:test';

const PORT = 3317;
const BASE_URL = `http://127.0.0.1:${PORT}`;
const GATEWAY_API_KEY = 'test-gateway-key';
const authHeaders = { Authorization: `Bearer ${GATEWAY_API_KEY}` };
const jsonAuthHeaders = { ...authHeaders, 'Content-Type': 'application/json' };
let dataDir;
let dataFile;
let server;

const waitForServer = async () => {
  const deadline = Date.now() + 8000;
  while (Date.now() < deadline) {
    try {
      const response = await fetch(`${BASE_URL}/api/agents`, { headers: authHeaders });
      if (response.ok) return;
    } catch (_) {
      // Retry until the spawned gateway is listening.
    }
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
      GATEWAY_API_KEY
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
  dataDir = await mkdtemp(join(tmpdir(), 'awwal-pairing-test-'));
  dataFile = join(dataDir, 'gateway-store.json');
  await startServer();
});

after(async () => {
  await stopServer();
  await rm(dataDir, { recursive: true, force: true });
});

test('pairing keys are permanent until revoked', async () => {
  const createResponse = await fetch(`${BASE_URL}/api/vault/pairing-tokens`, {
    method: 'POST',
    headers: jsonAuthHeaders,
    body: JSON.stringify({
      label: 'Hermes VPS',
      agentType: 'hermes',
      capabilities: ['chat', 'thoughts', 'genui']
    })
  });

  assert.equal(createResponse.status, 201);
  const created = await createResponse.json();
  assert.equal(created.label, 'Hermes VPS');
  assert.match(created.secret, /^um_/);
  assert.equal(Object.hasOwn(created, 'expiresAt'), false);

  const listResponse = await fetch(`${BASE_URL}/api/vault/pairing-tokens`, { headers: authHeaders });
  assert.equal(listResponse.status, 200);
  const listed = await listResponse.json();
  assert.equal(listed.tokens.length, 1);
  assert.equal(listed.tokens[0].tokenId, created.tokenId);
  assert.equal(Object.hasOwn(listed.tokens[0], 'secret'), false);
  assert.equal(Object.hasOwn(listed.tokens[0], 'expiresAt'), false);
  const persistedStore = await readFile(dataFile, 'utf8');
  assert.equal(persistedStore.includes(created.secret), false);
  assert.equal(listed.tokens[0].revokedAt, null);
});

test('pairing token list rejects non-local clients before exposing secrets', async () => {
  const response = await fetch(`${BASE_URL}/api/vault/pairing-tokens`, {
    headers: {
      ...authHeaders,
      'X-Forwarded-For': '203.0.113.10'
    }
  });

  assert.equal(response.status, 403);
});

test('pairing keys survive gateway restart until revoked', async () => {
  const createResponse = await fetch(`${BASE_URL}/api/vault/pairing-tokens`, {
    method: 'POST',
    headers: jsonAuthHeaders,
    body: JSON.stringify({
      label: 'Restart Durable Key',
      agentType: 'hermes',
      capabilities: ['chat']
    })
  });
  assert.equal(createResponse.status, 201);
  const created = await createResponse.json();

  await stopServer();
  await startServer();

  const listAfterRestart = await fetch(`${BASE_URL}/api/vault/pairing-tokens`, { headers: authHeaders });
  assert.equal(listAfterRestart.status, 200);
  const persisted = await listAfterRestart.json();
  const restored = persisted.tokens.find((token) => token.tokenId === created.tokenId);
  assert.ok(restored);
  assert.equal(restored.label, 'Restart Durable Key');
  assert.equal(Object.hasOwn(restored, 'secret'), false);
  assert.equal(restored.revokedAt, null);

  const revokeResponse = await fetch(`${BASE_URL}/api/vault/revoke`, {
    method: 'POST',
    headers: jsonAuthHeaders,
    body: JSON.stringify({ tokenId: created.tokenId })
  });
  assert.equal(revokeResponse.status, 200);

  await stopServer();
  await startServer();

  const listAfterRevokeRestart = await fetch(`${BASE_URL}/api/vault/pairing-tokens`, { headers: authHeaders });
  assert.equal(listAfterRevokeRestart.status, 200);
  const afterRevoke = await listAfterRevokeRestart.json();
  assert.equal(afterRevoke.tokens.some((token) => token.tokenId === created.tokenId), false);
});

test('pairing keys can be renamed, rescoped, and regenerated', async () => {
  const createResponse = await fetch(`${BASE_URL}/api/vault/pairing-tokens`, {
    method: 'POST',
    headers: jsonAuthHeaders,
    body: JSON.stringify({
      label: 'Editable Key',
      agentType: 'hermes',
      capabilities: []
    })
  });
  assert.equal(createResponse.status, 201);
  const created = await createResponse.json();

  const updateResponse = await fetch(`${BASE_URL}/api/vault/pairing-tokens/${created.tokenId}`, {
    method: 'PATCH',
    headers: jsonAuthHeaders,
    body: JSON.stringify({
      label: 'Edited Key',
      capabilities: ['calendar', 'files']
    })
  });
  assert.equal(updateResponse.status, 200);
  const updated = await updateResponse.json();
  assert.equal(updated.token.label, 'Edited Key');
  assert.deepEqual(updated.token.capabilities, ['calendar', 'files']);
  assert.equal(Object.hasOwn(updated.token, 'secret'), false);

  const regenerateResponse = await fetch(`${BASE_URL}/api/vault/pairing-tokens/${created.tokenId}/regenerate`, {
    method: 'POST',
    headers: authHeaders
  });
  assert.equal(regenerateResponse.status, 200);
  const regenerated = await regenerateResponse.json();
  assert.match(regenerated.token.secret, /^um_/);
  assert.notEqual(regenerated.token.secret, created.secret);
  assert.equal(regenerated.token.claimedAt, null);
});

test('connected agents expose rich runtime capabilities only to gateway callers', async () => {
  const unauthorized = await fetch(`${BASE_URL}/api/agents/hermes/capabilities`);
  assert.equal(unauthorized.status, 401);

  const response = await fetch(`${BASE_URL}/api/agents/hermes/capabilities`, { headers: authHeaders });
  assert.equal(response.status, 200);
  const payload = await response.json();

  assert.equal(payload.agentId, 'hermes');
  assert.ok(Array.isArray(payload.capabilities));
  assert.equal(payload.runtimeCapabilities.streaming, true);
  assert.equal(payload.runtimeCapabilities.commands, true);
  assert.equal(typeof payload.runtimeCapabilities.attachments.files, 'boolean');
});

test('connected agents expose slash commands only to gateway callers', async () => {
  const unauthorized = await fetch(`${BASE_URL}/api/agents/hermes/commands`);
  assert.equal(unauthorized.status, 401);

  const response = await fetch(`${BASE_URL}/api/agents/hermes/commands`, { headers: authHeaders });
  assert.equal(response.status, 200);
  const payload = await response.json();

  assert.equal(payload.agentId, 'hermes');
  assert.ok(payload.commands.some((command) => command.name === 'help'));
  assert.ok(payload.commands.some((command) => command.name === 'tools'));
  assert.ok(payload.commands.every((command) => !command.name.startsWith('/')));
});

test('slash command execution routes through the selected agent only for gateway callers', async () => {
  const body = JSON.stringify({
    sessionId: 'default',
    command: 'help',
    args: {},
    rawText: '/help'
  });
  const unauthorized = await fetch(`${BASE_URL}/api/agents/hermes/commands/execute`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body
  });
  assert.equal(unauthorized.status, 401);

  const response = await fetch(`${BASE_URL}/api/agents/hermes/commands/execute`, {
    method: 'POST',
    headers: jsonAuthHeaders,
    body
  });
  assert.equal(response.status, 200);
  const payload = await response.json();

  assert.equal(payload.success, true);
  assert.match(payload.text, /Hermes/i);
  assert.match(payload.text, /\/tools/);
});

test('audit events require gateway auth and track safe operations', async () => {
  const unauthorized = await fetch(`${BASE_URL}/api/audit/events`);
  assert.equal(unauthorized.status, 401);

  const response = await fetch(`${BASE_URL}/api/audit/events`, { headers: authHeaders });
  assert.equal(response.status, 200);
  const payload = await response.json();

  assert.ok(Array.isArray(payload.events));
  assert.ok(payload.events.some((event) => event.type === 'vault.token.created'));
  assert.ok(payload.events.every((event) => !JSON.stringify(event.details || {}).includes(GATEWAY_API_KEY)));
});

test('slash command execution preserves agent command errors', async () => {
  const response = await fetch(`${BASE_URL}/api/agents/hermes/commands/execute`, {
    method: 'POST',
    headers: jsonAuthHeaders,
    body: JSON.stringify({
      sessionId: 'default',
      command: 'does_not_exist',
      args: {},
      rawText: '/does_not_exist'
    })
  });

  assert.equal(response.status, 404);
  const payload = await response.json();
  assert.equal(payload.success, false);
  assert.match(payload.error, /Unknown command/);
});
