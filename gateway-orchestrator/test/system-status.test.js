import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import express from 'express';
import { after, before, test } from 'node:test';
import { createDeviceCredential } from '../lib/deviceCredentials.js';
import { probeBridgeDetail } from '../lib/healthRoutes.js';
import { db } from '../lib/sharedState.js';
import { buildSystemStatus } from '../lib/systemStatus.js';
import { rateLimitPolicies } from '../middleware/rateLimit.js';
import { registerSystemRoutes } from '../routes/system.js';

const FORBIDDEN_KEY = /(secret|token|password|apiKey|api_key)/i;

const forbiddenKeys = (value, path = '$') => {
  if (Array.isArray(value)) return value.flatMap((item, index) => forbiddenKeys(item, `${path}[${index}]`));
  if (value && typeof value === 'object') {
    return Object.entries(value).flatMap(([key, item]) => [
      ...(FORBIDDEN_KEY.test(key) ? [`${path}.${key}`] : []),
      ...forbiddenKeys(item, `${path}.${key}`)
    ]);
  }
  return [];
};

const baseConfig = (overrides = {}) => ({
  nodeEnv: 'production',
  gatewayId: 'b979c684-82ed-48b6-8f48-b3cae3d53b27',
  gatewayVersion: '1.2.0',
  gatewayApiKey: 'operator-key-value',
  publicGatewayBaseUrl: 'https://awwal.example',
  hermesBridge: { enabled: true, bridgeKey: 'bridge-key-value', rpcUrl: 'ws://127.0.0.1:9119/api/ws', rpcToken: 'rpc-token-value', publicBasePath: '/agents/hermes' },
  openclawBridge: { enabled: false, upstreamUrl: 'http://127.0.0.1:18789', upstreamKey: 'up-key', publicBasePath: '/agents/openclaw' },
  ...overrides
});

const fakeDb = () => ({
  agents: new Map([
    ['hermes', { agentId: 'hermes', name: 'Hermes', type: 'hermes', status: 'connected', endpoint: 'https://awwal.example/agents/hermes', apiKey: 'bridge-key-value', capabilities: ['chat', 'thoughts'] }],
    ['custom', { agentId: 'custom', name: 'Custom', type: 'custom', status: 'connected', endpoint: 'https://agent.example', apiKey: 'custom-key', capabilities: ['chat'] }],
    ['aether', { agentId: 'aether', name: 'Aether', type: 'aether', endpoint: 'http://localhost:3000/api/mock-agents/aether', apiKey: 'dev', capabilities: [] }]
  ]),
  devices: new Map([
    ['d1', { deviceId: 'd1', label: 'Private phone label', revokedAt: null }],
    ['d2', { deviceId: 'd2', label: 'Old phone', revokedAt: 5 }]
  ]),
  gatewayIdentity: { gatewayId: '', ownerAccountId: 'acct-1' }
});

const build = (overrides = {}) => buildSystemStatus({
  config: baseConfig(),
  getStore: () => ({ kind: 'file', healthCheck: async () => true }),
  isDraining: () => false,
  startedAt: Date.parse('2026-11-03T10:00:00Z'),
  now: () => Date.parse('2026-11-04T10:00:00Z'),
  probes: { bridge: async () => ({ healthy: true, latencyMs: 38, checkedAt: '2026-11-04T10:00:00.000Z', cached: false, errorCode: null }) },
  streamRuns: { stats: () => ({ active: 1, detached: 0, retained: 4, bufferedBytes: 18234, limits: { retryMs: 3000, maxFramesPerStream: 4000, maxBytesPerStream: 1048576, totalBytes: 33554432, retentionSeconds: 300, detachGraceSeconds: 120 } }) },
  webhooks: { summary: () => ({ enabled: true, endpoints: 2, enabledEndpoints: 1, pendingDeliveries: 0, failedDeliveries24h: 1, lastDeliveryAt: '2026-11-04T09:00:00.000Z', autoDisabledEndpoints: 0 }) },
  pluginHost: { describe: () => [{ name: 'secret-redaction', version: '1.0.0', description: 'x', hooks: ['beforeAgentRequest'], status: 'loaded', stats: { invocations: 12, errors: 0, lastErrorAt: null }, metrics: { redactedMessages: 1 } }] },
  rateLimitPolicies,
  db: fakeDb(),
  bridgeStatus: () => null,
  packageVersion: '1.0.0',
  nodeVersion: 'v26.13.0',
  ...overrides
});

test('a healthy gateway reports ok with every documented field', async () => {
  const status = await build();
  assert.equal(status.status, 'ok');
  assert.deepEqual(Object.keys(status), ['status', 'checkedAt', 'gateway', 'store', 'bridges', 'agents', 'streams', 'webhooks', 'plugins', 'rateLimits', 'devices']);
  assert.deepEqual(status.gateway, {
    gatewayId: 'b979c684-82ed-48b6-8f48-b3cae3d53b27',
    version: '1.2.0',
    packageVersion: '1.0.0',
    apiVersion: '2026-07-15',
    nodeVersion: 'v26.13.0',
    environment: 'production',
    startedAt: '2026-11-03T10:00:00.000Z',
    uptimeSeconds: 86400,
    draining: false,
    publicBaseUrl: 'https://awwal.example'
  });
  assert.equal(status.store.kind, 'file');
  assert.equal(status.store.healthy, true);
  assert.deepEqual(status.bridges[0], {
    id: 'hermes', type: 'hermes', enabled: true, basePath: '/agents/hermes', transport: 'native-rpc',
    healthy: true, latencyMs: 38, checkedAt: '2026-11-04T10:00:00.000Z', cached: false, errorCode: null
  });
  assert.deepEqual(status.bridges[1], {
    id: 'openclaw', type: 'openclaw', enabled: false, basePath: '/agents/openclaw', transport: 'openai-compatible',
    healthy: null, latencyMs: null, checkedAt: null, cached: false, errorCode: null
  });
  assert.deepEqual(status.agents.map((agent) => [agent.agentId, agent.source, agent.status]), [
    ['hermes', 'bridge', 'connected'], ['custom', 'external', 'connected'], ['aether', 'mock', 'connected']
  ]);
  assert.deepEqual(status.agents[0], { agentId: 'hermes', name: 'Hermes', type: 'hermes', status: 'connected', source: 'bridge', capabilities: ['chat', 'thoughts'] });
  assert.equal(status.streams.bufferedBytes, 18234);
  assert.equal(status.streams.limits.detachGraceSeconds, 120);
  assert.deepEqual(status.webhooks, { enabled: true, endpoints: 2, enabledEndpoints: 1, pendingDeliveries: 0, failedDeliveries24h: 1, lastDeliveryAt: '2026-11-04T09:00:00.000Z' });
  assert.deepEqual(status.plugins, [{ name: 'secret-redaction', version: '1.0.0', hooks: ['beforeAgentRequest'], status: 'loaded', stats: { invocations: 12, errors: 0, lastErrorAt: null }, metrics: { redactedMessages: 1 } }]);
  assert.deepEqual(status.rateLimits.map((policy) => policy.name), ['api', 'setup', 'chat-stream']);
  assert.deepEqual(status.devices, { active: 1 });
  const text = JSON.stringify(status);
  for (const secret of ['operator-key-value', 'bridge-key-value', 'rpc-token-value', 'custom-key', 'up-key', 'ws://127.0.0.1:9119', 'https://agent.example', 'Private phone label', 'acct-1']) {
    assert.equal(text.includes(secret), false, `${secret} must not leak`);
  }
  assert.deepEqual(forbiddenKeys(status), []);
});

test('degraded and down states', async () => {
  const unhealthyBridge = { bridge: async () => ({ healthy: false, latencyMs: 3000, checkedAt: 'x', cached: false, errorCode: 'RPC_TIMEOUT' }) };
  const degraded = await build({ probes: unhealthyBridge });
  assert.equal(degraded.status, 'degraded');
  assert.equal(degraded.bridges[0].errorCode, 'RPC_TIMEOUT');
  assert.equal(degraded.bridges[0].latencyMs, 3000);

  const draining = await build({ isDraining: () => true });
  assert.equal(draining.status, 'degraded');
  assert.equal(draining.gateway.draining, true);

  const autoDisabled = await build({ webhooks: { summary: () => ({ enabled: true, endpoints: 1, enabledEndpoints: 0, pendingDeliveries: 0, failedDeliveries24h: 10, lastDeliveryAt: null, autoDisabledEndpoints: 1 }) } });
  assert.equal(autoDisabled.status, 'degraded');

  const down = await build({ getStore: () => ({ kind: 'postgres', healthCheck: async () => { throw new Error('db down'); } }) });
  assert.equal(down.status, 'down');
  assert.equal(down.store.healthy, false);
  assert.equal(down.store.kind, 'postgres');

  const disabledBridgeIgnored = await build({ config: baseConfig({ hermesBridge: { enabled: false } }), probes: unhealthyBridge });
  assert.equal(disabledBridgeIgnored.status, 'ok');
  assert.equal(disabledBridgeIgnored.bridges[0].healthy, null);
});

test('edge cases: no plugins, webhooks disabled, empty public URL, live bridge status, null metrics', async () => {
  const status = await build({
    config: baseConfig({ publicGatewayBaseUrl: '' }),
    pluginHost: { describe: () => [{ name: 'run-metrics', version: '1.0.0', hooks: ['onRunCompleted'], status: 'loaded', stats: { invocations: 0, errors: 1, lastErrorAt: 'x' }, metrics: null }] },
    webhooks: { summary: () => ({ enabled: false, endpoints: 5, enabledEndpoints: 5, pendingDeliveries: 5, failedDeliveries24h: 5, lastDeliveryAt: 'x' }) },
    bridgeStatus: (agentId) => (agentId === 'hermes' ? 'reconnecting' : null)
  });
  assert.equal(status.gateway.publicBaseUrl, '');
  assert.equal(status.plugins[0].metrics, null);
  assert.deepEqual(status.webhooks, { enabled: false, endpoints: 0, enabledEndpoints: 0, pendingDeliveries: 0, failedDeliveries24h: 0, lastDeliveryAt: null });
  assert.equal(status.agents[0].status, 'reconnecting');
  assert.equal((await build({ pluginHost: null })).plugins.length, 0);
});

test('a hanging probe is bounded and reported as a timeout', async () => {
  const startedAt = Date.now();
  const status = await build({ probeTimeoutMs: 100, now: () => Date.now(), startedAt, probes: { bridge: () => new Promise(() => {}) } });
  assert.ok(Date.now() - startedAt < 1000);
  assert.equal(status.bridges[0].healthy, false);
  assert.equal(status.bridges[0].errorCode, 'RPC_TIMEOUT');
});

test('probeBridgeDetail maps OpenClaw health and Hermes detail probes', async () => {
  const openclaw = { enabled: true, upstreamUrl: 'http://127.0.0.1:18789' };
  assert.equal((await probeBridgeDetail('openclaw', openclaw, { fetchWithTimeout: async () => ({ ok: true }) })).healthy, true);
  assert.equal((await probeBridgeDetail('openclaw', openclaw, { fetchWithTimeout: async () => ({ ok: false }) })).errorCode, 'UPSTREAM_UNHEALTHY');
  assert.equal((await probeBridgeDetail('openclaw', openclaw, { fetchWithTimeout: async () => { throw new Error('x'); } })).errorCode, 'UPSTREAM_UNREACHABLE');
  assert.equal((await probeBridgeDetail('openclaw', { enabled: true, upstreamUrl: '' }, {})).errorCode, 'NOT_CONFIGURED');
  assert.equal((await probeBridgeDetail('openclaw', { enabled: false }, {})).healthy, null);
  const cached = await probeBridgeDetail('hermes', { enabled: true }, {
    hermesRpcDetailProbe: async () => ({ ready: true, latencyMs: 12, checkedAt: 'iso', cached: true, errorCode: null })
  });
  assert.deepEqual(cached, { healthy: true, latencyMs: 12, checkedAt: 'iso', cached: true, errorCode: null });
});

test('status requires gateway:read', async () => {
  const app = express();
  registerSystemRoutes(app, { config: baseConfig(), getStore: () => null, db: fakeDb(), probes: {} });
  const { token, device } = createDeviceCredential({ devices: db.devices, scopes: ['chat:write'] });
  const server = app.listen(0);
  try {
    const base = `http://127.0.0.1:${server.address().port}`;
    const forbidden = await fetch(`${base}/api/system/status`, { headers: { Authorization: `Bearer ${token}` } });
    assert.equal(forbidden.status, 403);
    const forbiddenDoc = await fetch(`${base}/api/openapi.json`, { headers: { Authorization: `Bearer ${token}` } });
    assert.equal(forbiddenDoc.status, 403);
  } finally {
    server.close();
    db.devices.delete(device.deviceId);
  }
});

// ---------------------------------------------------------------------------
// Spawned gateway with real secrets configured: nothing may leak.
// ---------------------------------------------------------------------------
const PORT = 3333;
const BASE_URL = `http://127.0.0.1:${PORT}`;
const SECRETS = {
  GATEWAY_API_KEY: 'system-status-operator-key-9f2c',
  HERMES_BRIDGE_KEY: 'system-status-bridge-key-41aa',
  HERMES_RPC_TOKEN: 'system-status-rpc-token-77bd'
};
let gateway;

before(async () => {
  gateway = spawn(process.execPath, ['server.js'], {
    cwd: new URL('..', import.meta.url),
    env: {
      ...process.env,
      ...SECRETS,
      PORT: String(PORT),
      NODE_ENV: 'development',
      ENABLE_MOCK_AGENTS: 'true',
      ENABLE_DEV_SEED: 'true',
      AWWAL_GATEWAY_DATA_FILE: `/tmp/awwal-system-status-${process.pid}.json`,
      HERMES_BRIDGE_ENABLED: 'true',
      // Local closed port: the probe fails fast without touching any real host.
      HERMES_RPC_URL: 'ws://127.0.0.1:9/api/ws',
      AWWAL_GATEWAY_PLUGINS: 'secret-redaction,run-metrics',
      AWWAL_WEBHOOK_ALLOW_PRIVATE_NETWORKS: 'true',
      AWWAL_WEBHOOK_ALLOW_HTTP: 'true'
    },
    stdio: ['ignore', 'pipe', 'pipe']
  });
  const deadline = Date.now() + 8000;
  while (Date.now() < deadline) {
    try {
      if ((await fetch(`${BASE_URL}/healthz`)).ok) return;
    } catch (_) {
      // Retry until the gateway listens.
    }
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  throw new Error('System status test gateway did not start in time.');
});

after(async () => {
  if (!gateway) return;
  const stopped = new Promise((resolve) => gateway.once('exit', resolve));
  gateway.kill();
  await stopped;
});

test('the spawned gateway serves status without leaking configured secrets', async () => {
  const operator = { Authorization: `Bearer ${SECRETS.GATEWAY_API_KEY}` };
  assert.equal((await fetch(`${BASE_URL}/api/system/status`)).status, 401);

  const created = await (await fetch(`${BASE_URL}/api/webhooks/endpoints`, {
    method: 'POST',
    headers: { ...operator, 'Content-Type': 'application/json' },
    // Subscribed to an event this test never triggers, so nothing is ever sent.
    body: JSON.stringify({ url: 'http://127.0.0.1:9/never', events: ['device.revoked'] })
  })).json();
  assert.match(created.secret, /^whsec_/);

  const response = await fetch(`${BASE_URL}/api/system/status`, { headers: operator });
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('cache-control'), 'no-store');
  const status = await response.json();
  assert.equal(status.status, 'degraded', 'Hermes RPC is unreachable');
  assert.equal(status.bridges[0].enabled, true);
  assert.equal(status.bridges[0].healthy, false);
  assert.equal(status.bridges[0].errorCode, 'RPC_UNAVAILABLE');
  assert.equal(status.webhooks.endpoints, 1);
  assert.deepEqual(status.plugins.map((plugin) => plugin.name), ['secret-redaction', 'run-metrics']);
  assert.ok(status.plugins.every((plugin) => plugin.metrics && typeof plugin.metrics === 'object'));
  assert.ok(status.agents.some((agent) => agent.source === 'mock'));
  assert.equal(status.gateway.environment, 'development');
  const text = JSON.stringify(status);
  for (const value of [...Object.values(SECRETS), created.secret, 'ws://127.0.0.1:9', '127.0.0.1:9/never', '/tmp/awwal-system-status']) {
    assert.equal(text.includes(value), false, `${value} leaked`);
  }
  assert.deepEqual(forbiddenKeys(status), []);

  const again = await (await fetch(`${BASE_URL}/api/system/status`, { headers: operator })).json();
  assert.equal(again.bridges[0].cached, true, 'the Hermes probe reuses the 5 s cache');

  const openapi = await fetch(`${BASE_URL}/api/openapi.json`, { headers: operator });
  assert.equal(openapi.status, 200);
  const document = await openapi.json();
  assert.equal(document.openapi, '3.2.0');
  assert.deepEqual(document.servers, [{ url: BASE_URL }]);
  assert.equal(JSON.stringify(document).includes(SECRETS.HERMES_RPC_TOKEN), false);
});
