import assert from 'node:assert/strict';
import express from 'express';
import { after, before, test } from 'node:test';
import { createDeviceCredential } from '../lib/deviceCredentials.js';
import { db } from '../lib/sharedState.js';
import { registerAgentRoutes } from '../routes/agents.js';

// Phone route POST /api/agents/:agentId/sessions/:sessionId/rewind (T3-F2): proxies to the
// agent bridge, passes the status through and keeps Retry-After on a 503.
const received = [];
let bridgeReply = { status: 200, body: {} };
let bridgeServer;
let gatewayServer;
let gatewayUrl;
let token;
let deviceId;

const listen = (app) => new Promise((resolve) => {
  const server = app.listen(0, '127.0.0.1', () => resolve(server));
});

before(async () => {
  const bridge = express();
  bridge.use(express.json());
  bridge.post('/bridge/sessions/:sessionId/rewind', (req, res) => {
    received.push({ sessionId: req.params.sessionId, body: req.body, auth: req.get('authorization'), requestId: req.get('x-request-id') });
    if (bridgeReply.retryAfter) res.setHeader('Retry-After', bridgeReply.retryAfter);
    if (bridgeReply.bare) return res.status(bridgeReply.status).send('Cannot POST');
    return res.status(bridgeReply.status).json(bridgeReply.body);
  });
  bridgeServer = await listen(bridge);
  const bridgeUrl = `http://127.0.0.1:${bridgeServer.address().port}/bridge`;

  db.agents.set('hermes', { agentId: 'hermes', name: 'Hermes', type: 'hermes', endpoint: bridgeUrl, apiKey: 'bridge-secret' });
  db.agents.set('offline', { agentId: 'offline', name: 'Offline', type: 'hermes', endpoint: 'http://127.0.0.1:9/none', apiKey: 'x' });
  const credential = createDeviceCredential({ devices: db.devices, scopes: ['agents:read', 'agents:execute'] });
  token = credential.token;
  deviceId = credential.device.deviceId;

  const app = express();
  app.use(express.json());
  app.use((req, _res, next) => { req.awwalRequestId = 'req-rewind-route-1'; next(); });
  registerAgentRoutes(app);
  gatewayServer = await listen(app);
  gatewayUrl = `http://127.0.0.1:${gatewayServer.address().port}`;
});

after(async () => {
  db.agents.clear();
  db.devices.delete(deviceId);
  await new Promise((resolve) => gatewayServer.close(resolve));
  await new Promise((resolve) => bridgeServer.close(resolve));
});

const rewind = (agentId, body = {
  turns: 1,
  expectedLastUserMessageId: 'hermes_abc123',
  clientRequestId: 'rw_0123456789abcdef'
}) => fetch(`${gatewayUrl}/api/agents/${agentId}/sessions/stored%2F1/rewind`, {
  method: 'POST',
  headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
  body: JSON.stringify(body)
});

test('a successful rewind is proxied with only the contract fields and audited', async () => {
  const success = { success: true, sessionId: 'stored/1', rewoundTurns: 1, prefill: 'draft', notice: '↶ Undid 1 turn (2 message(s)).' };
  bridgeReply = { status: 200, body: success };
  received.length = 0;
  const auditsBefore = db.auditEvents.length;
  const response = await rewind('hermes', {
    turns: 1,
    expectedLastUserMessageId: 'hermes_abc123',
    clientRequestId: 'rw_0123456789abcdef',
    text: 'never forwarded'
  });
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), success);
  assert.equal(received.length, 1);
  assert.equal(received[0].sessionId, 'stored/1');
  assert.equal(received[0].auth, 'Bearer bridge-secret');
  assert.equal(received[0].requestId, 'req-rewind-route-1');
  assert.deepEqual(received[0].body, {
    turns: 1,
    expectedLastUserMessageId: 'hermes_abc123',
    clientRequestId: 'rw_0123456789abcdef'
  });
  assert.equal(db.auditEvents.length, auditsBefore + 1);
  assert.equal(db.auditEvents[0].type, 'agent.session.rewound');
  assert.equal(JSON.stringify(db.auditEvents[0]).includes('draft'), false);
});

test('409 and 400 bridge errors pass through unchanged', async () => {
  for (const [status, code] of [[409, 'TRANSCRIPT_DIVERGED'], [409, 'SESSION_BUSY'], [400, 'INVALID_TURNS'], [404, 'SESSION_NOT_FOUND']]) {
    bridgeReply = { status, body: { success: false, error: 'x', code } };
    const response = await rewind('hermes');
    assert.equal(response.status, status);
    assert.equal((await response.json()).code, code);
  }
});

test('a 503 HISTORY_UNAVAILABLE keeps Retry-After: 15', async () => {
  bridgeReply = {
    status: 503,
    retryAfter: '15',
    body: { success: false, error: 'Hermes conversation history is temporarily unavailable.', code: 'HISTORY_UNAVAILABLE', retryAfterSeconds: 15 }
  };
  const response = await rewind('hermes');
  assert.equal(response.status, 503);
  assert.equal(response.headers.get('retry-after'), '15');
  const body = await response.json();
  assert.equal(body.code, 'HISTORY_UNAVAILABLE');
  assert.equal(body.retryAfterSeconds, 15);
});

test('an agent endpoint without the route reads as REWIND_UNSUPPORTED', async () => {
  bridgeReply = { status: 404, bare: true };
  const response = await rewind('hermes');
  assert.equal(response.status, 501);
  assert.equal((await response.json()).code, 'REWIND_UNSUPPORTED');
});

test('unknown agents are 404 AGENT_NOT_FOUND and unreachable agents are 502 REWIND_FAILED', async () => {
  const missing = await rewind('nobody');
  assert.equal(missing.status, 404);
  assert.equal((await missing.json()).code, 'AGENT_NOT_FOUND');

  const offline = await rewind('offline');
  assert.equal(offline.status, 502);
  const body = await offline.json();
  assert.equal(body.code, 'REWIND_FAILED');
  assert.equal(body.error, 'Offline conversation update is unavailable.');
});
