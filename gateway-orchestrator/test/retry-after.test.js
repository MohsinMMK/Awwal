import assert from 'node:assert/strict';
import express from 'express';
import { readdir, readFile } from 'node:fs/promises';
import { join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import test from 'node:test';
import { requireBridgeAuth } from '../adapters/awwalAgentContract.js';
import { registerHealthRoutes } from '../lib/healthRoutes.js';
import {
  parseRetryAfter,
  proxyStatus,
  sendJsonStatus,
  sendProxiedJson,
  sendServiceUnavailable
} from '../lib/httpErrors.js';
import { registerDeviceRoutes } from '../routes/devices.js';
import { registerMobileSetupRoutes } from '../setup/mobileSetupRoutes.js';

const ROOT = fileURLToPath(new URL('..', import.meta.url));

const listen = (app) => {
  const server = app.listen(0);
  return { server, baseUrl: `http://127.0.0.1:${server.address().port}` };
};

const assertRetryAfter = async (response, { seconds, code }) => {
  assert.equal(response.status, 503);
  assert.equal(response.headers.get('retry-after'), String(seconds));
  assert.equal(response.headers.get('cache-control'), 'no-store');
  const body = await response.json();
  assert.equal(body.retryAfterSeconds, seconds);
  if (code) {
    assert.equal(body.code, code);
    assert.equal(body.success, false);
    assert.equal(typeof body.error, 'string');
  }
  return body;
};

test('readyz not ready carries Retry-After and keeps its JSON shape', async () => {
  const app = express();
  registerHealthRoutes(app, {
    config: { hermesBridge: { enabled: false }, openclawBridge: { enabled: false } },
    getStore: () => ({ healthCheck: async () => { throw new Error('down'); } }),
    fetchWithTimeout: async () => ({ ok: true })
  });
  const { server, baseUrl } = listen(app);
  try {
    const body = await assertRetryAfter(await fetch(`${baseUrl}/readyz`), { seconds: 5 });
    assert.equal(body.status, 'not_ready');
    assert.equal(body.checks.store, false);
  } finally {
    server.close();
  }
});

test('requireBridgeAuth without a configured key answers 503 BRIDGE_NOT_CONFIGURED', async () => {
  const app = express();
  app.get('/bridge', requireBridgeAuth(''), (_req, res) => res.json({ ok: true }));
  const { server, baseUrl } = listen(app);
  try {
    const body = await assertRetryAfter(await fetch(`${baseUrl}/bridge`), { seconds: 300, code: 'BRIDGE_NOT_CONFIGURED' });
    assert.equal(body.error, 'Bridge API key is not configured.');
  } finally {
    server.close();
  }
});

test('cloud pairing exchange without a verifier answers 503 CLOUD_PAIRING_NOT_CONFIGURED', async () => {
  const app = express();
  app.use(express.json());
  registerDeviceRoutes(app, { verifyPairingGrant: null });
  const { server, baseUrl } = listen(app);
  try {
    const response = await fetch(`${baseUrl}/api/setup/exchange`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ grant: 'x' })
    });
    await assertRetryAfter(response, { seconds: 300, code: 'CLOUD_PAIRING_NOT_CONFIGURED' });
  } finally {
    server.close();
  }
});

const setupHarness = ({ gatewayId = '', rpcReady = false } = {}) => {
  const app = express();
  app.use(express.json());
  const db = {
    agents: new Map(),
    sessions: new Map(),
    setupCodes: new Map(),
    devices: new Map(),
    gatewayIdentity: { gatewayId, ownerAccountId: '' }
  };
  const pass = (_req, _res, next) => next();
  registerMobileSetupRoutes(app, {
    config: {
      port: 3000,
      gatewayId,
      publicGatewayBaseUrl: 'https://awwal.test',
      hermesBridge: { enabled: true, bridgeKey: 'bridge-key', rpcUrl: 'ws://127.0.0.1:1/api/ws', rpcToken: 'rpc' }
    },
    db,
    requireGatewayAuth: pass,
    requireOperatorAuth: pass,
    requireOwnerAuth: pass,
    requirePhoneScope: () => pass,
    setupCodeRateLimiter: pass,
    persistAuthState: async () => {},
    recordAuditEvent: () => {},
    seedBridgeAgents: () => {},
    validateAgentManifest: async () => { throw new Error('unused'); },
    upsertAgent: (agent) => agent,
    upsertDefaultSession: () => {},
    sanitizeAgent: (agent) => agent,
    fetchWithTimeout: async () => ({ ok: true }),
    hermesRpcProbe: async () => rpcReady
  });
  return listen(app);
};

test('setup routes answer 503 GATEWAY_NOT_ENROLLED before enrollment', async () => {
  const { server, baseUrl } = setupHarness();
  try {
    await assertRetryAfter(await fetch(`${baseUrl}/api/setup/codes`, { method: 'POST' }), {
      seconds: 60,
      code: 'GATEWAY_NOT_ENROLLED'
    });
  } finally {
    server.close();
  }
});

test('connect-hermes answers 503 HERMES_RPC_UNAVAILABLE when the RPC probe fails', async () => {
  const { server, baseUrl } = setupHarness({ gatewayId: 'b979c684-82ed-48b6-8f48-b3cae3d53b27' });
  try {
    await assertRetryAfter(await fetch(`${baseUrl}/api/setup/connect-hermes`, { method: 'POST' }), {
      seconds: 15,
      code: 'HERMES_RPC_UNAVAILABLE'
    });
  } finally {
    server.close();
  }
});

test('dynamic error mapping helpers never emit a 503 or 429 without Retry-After', async () => {
  const app = express();
  app.get('/dynamic/:status', (req, res) => sendJsonStatus(res, Number(req.params.status), { success: false, error: 'x' }));
  app.get('/proxied-json', (_req, res) => sendProxiedJson(res, {
    status: 503,
    headers: new Headers({ 'Retry-After': '42' })
  }, { success: false, error: 'upstream' }));
  app.get('/proxied-text', (_req, res) => proxyStatus(res, {
    status: 429,
    headers: new Headers()
  }).type('application/json').send('{"error":"slow down"}'));
  app.get('/direct', (_req, res) => sendServiceUnavailable(res, { error: 'Down', code: 'X', retryAfterSeconds: 7.2 }));
  const { server, baseUrl } = listen(app);
  try {
    const dynamic503 = await fetch(`${baseUrl}/dynamic/503`);
    assert.equal(dynamic503.headers.get('retry-after'), '30');
    assert.equal((await dynamic503.json()).code, 'SERVICE_UNAVAILABLE');
    const dynamic429 = await fetch(`${baseUrl}/dynamic/429`);
    assert.equal(dynamic429.status, 429);
    assert.equal(dynamic429.headers.get('retry-after'), '30');
    const dynamic404 = await fetch(`${baseUrl}/dynamic/404`);
    assert.equal(dynamic404.headers.get('retry-after'), null);

    const proxied = await fetch(`${baseUrl}/proxied-json`);
    assert.equal(proxied.status, 503);
    assert.equal(proxied.headers.get('retry-after'), '42');
    assert.equal((await proxied.json()).retryAfterSeconds, 42);

    const text = await fetch(`${baseUrl}/proxied-text`);
    assert.equal(text.status, 429);
    assert.equal(text.headers.get('retry-after'), '30');

    const direct = await fetch(`${baseUrl}/direct`);
    assert.equal(direct.headers.get('retry-after'), '8');
  } finally {
    server.close();
  }
});

test('parseRetryAfter accepts delay-seconds and HTTP-date', () => {
  assert.equal(parseRetryAfter('120'), 120);
  assert.equal(parseRetryAfter(''), null);
  assert.equal(parseRetryAfter('soon'), null);
  const now = Date.parse('2026-11-03T10:00:00Z');
  assert.equal(parseRetryAfter('Tue, 03 Nov 2026 10:01:00 GMT', now), 60);
});

const walkJs = async (dir) => {
  const entries = await readdir(dir, { withFileTypes: true });
  const files = [];
  for (const entry of entries) {
    if (['node_modules', 'test', 'data', '.git'].includes(entry.name)) continue;
    const full = join(dir, entry.name);
    if (entry.isDirectory()) files.push(...await walkJs(full));
    else if (entry.name.endsWith('.js')) files.push(full);
  }
  return files;
};

test('source guard: every 503 and every dynamic status goes through lib/httpErrors.js', async () => {
  const offenders = [];
  const literal503 = new RegExp(['status', '\\(\\s*503'].join(''));
  // `.status(` followed by anything other than a numeric literal is a dynamic status mapping.
  const dynamicStatus = /\.status\(\s*(?!\d)[^)]/;
  for (const file of await walkJs(ROOT)) {
    const rel = relative(ROOT, file);
    if (rel === join('lib', 'httpErrors.js')) continue;
    const source = await readFile(file, 'utf8');
    source.split('\n').forEach((line, index) => {
      if (literal503.test(line) || dynamicStatus.test(line) || /\bwriteHead\(\s*503/.test(line)) {
        offenders.push(`${rel}:${index + 1}: ${line.trim()}`);
      }
    });
  }
  assert.deepEqual(offenders, []);
});
