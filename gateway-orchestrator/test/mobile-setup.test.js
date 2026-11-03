import test from 'node:test';
import assert from 'node:assert/strict';
import express from 'express';
import { registerMobileSetupRoutes } from '../setup/mobileSetupRoutes.js';

const GATEWAY_KEY = 'gateway-setup-test-key';
const BRIDGE_KEY = 'bridge-setup-test-key';

const createHarness = (overrides = {}) => {
  const app = express();
  app.use(express.json());
  const db = {
    agents: new Map(),
    sessions: new Map(),
    setupCodes: new Map(),
    devices: new Map(),
    gatewayIdentity: {
      gatewayId: 'b979c684-82ed-48b6-8f48-b3cae3d53b27',
      ownerAccountId: '4d26d97c-7f58-44d9-8775-da2308d55034'
    }
  };
  let persistedCodes = [];

  const sanitizeAgent = (agent) => ({
    agentId: agent.agentId,
    name: agent.name,
    endpoint: agent.endpoint,
    type: agent.type || 'hermes',
    status: agent.status || 'connected',
    capabilities: agent.capabilities || [],
    commands: agent.commands || [],
    streamUrl: agent.streamUrl,
    actionUrl: agent.actionUrl,
    commandUrl: agent.commandUrl,
    validatedAt: agent.validatedAt
  });

  const upsertAgent = (agent) => {
    db.agents.set(agent.agentId, agent);
    return sanitizeAgent(agent);
  };

  registerMobileSetupRoutes(app, {
    setupCodeRateLimiter: (_req, _res, next) => next(),
    savePersistentStore: () => {
      persistedCodes = Array.from(db.setupCodes.entries()).map(([code, entry]) => ({ code, ...entry }));
    },
    config: {
      port: 3000,
      gatewayApiKey: GATEWAY_KEY,
      gatewayId: db.gatewayIdentity.gatewayId,
      ownerAccountId: db.gatewayIdentity.ownerAccountId,
      publicGatewayBaseUrl: 'https://awwal.test',
      hermesBridge: {
        enabled: true,
        bridgeKey: BRIDGE_KEY,
        rpcUrl: 'ws://127.0.0.1:8642/api/ws',
        rpcToken: 'rpc-token',
        upstreamUrl: 'http://127.0.0.1:8642',
        upstreamKey: 'upstream-key',
        publicBasePath: '/agents/hermes'
      }
    },
    db,
    requireGatewayAuth: (req, res, next) => {
      if (req.headers.authorization !== `Bearer ${GATEWAY_KEY}`) {
        return res.status(401).json({ error: 'Unauthorized' });
      }
      next();
    },
    seedBridgeAgents: () => {},
    validateAgentManifest: async ({ endpoint, apiKey, displayName }) => ({
      agentId: 'hermes',
      name: displayName || 'Hermes',
      endpoint,
      apiKey,
      type: 'hermes',
      capabilities: ['chat'],
      commands: [],
      streamUrl: `${endpoint}/stream`,
      actionUrl: `${endpoint}/action`,
      commandUrl: `${endpoint}/commands/execute`,
      validatedAt: new Date().toISOString()
    }),
    upsertAgent,
    upsertDefaultSession: () => {},
    sanitizeAgent,
    fetchWithTimeout: async () => ({ ok: false }),
    hermesRpcProbe: async () => true,
    ...overrides
  });

  return {
    app,
    db,
    getPersistedCodes: () => persistedCodes
  };
};

test('setup discover requires gateway auth', async () => {
  const { app } = createHarness();
  const server = app.listen(0);
  const port = server.address().port;
  try {
    const unauth = await fetch(`http://127.0.0.1:${port}/api/setup/discover`);
    assert.equal(unauth.status, 401);

    const authed = await fetch(`http://127.0.0.1:${port}/api/setup/discover`, {
      headers: { Authorization: `Bearer ${GATEWAY_KEY}` }
    });
    assert.equal(authed.status, 200);
    const payload = await authed.json();
    assert.equal(payload.gatewayUrl, 'https://awwal.test');
    assert.equal(payload.hermes.bridgeEnabled, true);
  } finally {
    server.close();
  }
});

test('setup code redeem is single use', async () => {
  const { app, db } = createHarness();
  const server = app.listen(0);
  const port = server.address().port;
  try {
    const created = await fetch(`http://127.0.0.1:${port}/api/setup/codes`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${GATEWAY_KEY}` }
    });
    assert.equal(created.status, 201);
    const { code, deepLink, httpsLink, qrDataUrl } = await created.json();
    assert.equal(deepLink, httpsLink);
    assert.match(httpsLink, /^https:\/\/awwal\.test\/setup\?code=/);
    assert.match(qrDataUrl, /^data:image\/png;base64,/);

    const redeemed = await fetch(`http://127.0.0.1:${port}/api/setup/codes/${code}`);
    assert.equal(redeemed.status, 200);
    const bundle = await redeemed.json();
    assert.equal(bundle.gatewayUrl, 'https://awwal.test');
    assert.match(bundle.gatewayApiKey, /^awd_/);
    assert.equal(bundle.gatewayApiKey, bundle.deviceToken);
    assert.notEqual(bundle.gatewayApiKey, GATEWAY_KEY);
    assert.equal(bundle.gatewayId, 'b979c684-82ed-48b6-8f48-b3cae3d53b27');
    assert.equal(db.devices.get(bundle.deviceId).secretHash.length, 64);
    assert.equal(JSON.stringify(db.devices.get(bundle.deviceId)).includes(bundle.deviceToken), false);
    assert.equal(bundle.agentId, 'hermes');

    const second = await fetch(`http://127.0.0.1:${port}/api/setup/codes/${code}`);
    assert.equal(second.status, 404);
  } finally {
    server.close();
  }
});

test('connect-hermes registers agent', async () => {
  const { app, db } = createHarness();
  const server = app.listen(0);
  const port = server.address().port;
  try {
    const response = await fetch(`http://127.0.0.1:${port}/api/setup/connect-hermes`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${GATEWAY_KEY}` }
    });
    assert.equal(response.status, 201);
    const payload = await response.json();
    assert.equal(payload.success, true);
    assert.equal(payload.agent.agentId, 'hermes');
    assert.ok(db.agents.has('hermes'));
  } finally {
    server.close();
  }
});

test('connect-hermes reports a stable client error when manifest validation fails', async () => {
  const { app, db } = createHarness({
    validateAgentManifest: async () => {
      throw new Error('manifest unavailable');
    }
  });
  const server = app.listen(0);
  const port = server.address().port;
  try {
    const response = await fetch(`http://127.0.0.1:${port}/api/setup/connect-hermes`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${GATEWAY_KEY}` }
    });
    assert.equal(response.status, 400);
    const payload = await response.json();
    assert.equal(payload.success, false);
    assert.equal(payload.code, 'HERMES_CONNECTION_FAILED');
    assert.equal(db.agents.has('hermes'), false);
  } finally {
    server.close();
  }
});

test('setup codes persist until redeemed', async () => {
  const { app, db, getPersistedCodes } = createHarness();
  const server = app.listen(0);
  const port = server.address().port;
  try {
    const created = await fetch(`http://127.0.0.1:${port}/api/setup/codes`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${GATEWAY_KEY}` }
    });
    assert.equal(created.status, 201);
    const { code } = await created.json();
    assert.equal(getPersistedCodes().length, 1);
    assert.notEqual(getPersistedCodes()[0].code, code);
    assert.match(getPersistedCodes()[0].code, /^[a-f0-9]{64}$/);
    assert.equal(JSON.stringify(getPersistedCodes()[0]).includes(GATEWAY_KEY), false);

    const saved = getPersistedCodes()[0];
    db.setupCodes.clear();
    db.setupCodes.set(saved.code, {
      codeHash: saved.code,
      gatewayUrl: saved.gatewayUrl,
      label: saved.label,
      agentId: saved.agentId,
      expiresAt: saved.expiresAt
    });
    assert.equal(db.setupCodes.size, 1);

    const redeemed = await fetch(`http://127.0.0.1:${port}/api/setup/codes/${code}`);
    assert.equal(redeemed.status, 200);
    assert.equal(getPersistedCodes().length, 0);
  } finally {
    server.close();
  }
});

test('setup page renders html', async () => {
  const { app } = createHarness();
  const server = app.listen(0);
  const port = server.address().port;
  try {
    const response = await fetch(`http://127.0.0.1:${port}/setup`);
    assert.equal(response.status, 200);
    const html = await response.text();
    assert.match(html, /Connect your phone/);
    assert.match(html, /https:\/\/awwal\.test/);
    assert.doesNotMatch(html, /cdn\.jsdelivr\.net/);
    assert.match(response.headers.get('content-security-policy'), /default-src 'none'/);
  } finally {
    server.close();
  }
});
