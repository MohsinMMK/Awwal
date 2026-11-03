import assert from 'node:assert/strict';
import express from 'express';
import { after, before, beforeEach, test } from 'node:test';
import { config } from '../config.js';
import { createDeviceCredential } from '../lib/deviceCredentials.js';
import { db } from '../lib/sharedState.js';
import { registerAgentRoutes } from '../routes/agents.js';

const OPERATOR_KEY = 'agent-removal-operator-key';
const AGENT_ID = 'removable-agent';
const original = {
  gatewayApiKey: config.gatewayApiKey,
  enableDevSeed: config.enableDevSeed
};
let server;
let baseUrl;

const resetState = () => {
  db.agents.clear();
  db.devices.clear();
  db.auditEvents.splice(0, db.auditEvents.length);
  db.agents.set(AGENT_ID, {
    agentId: AGENT_ID,
    name: 'Removable',
    endpoint: 'http://127.0.0.1:1/agent',
    apiKey: 'agent-upstream-key',
    type: 'custom',
    capabilities: ['chat']
  });
};

const removeAgent = (token, headers = {}) => fetch(`${baseUrl}/api/agents/${AGENT_ID}`, {
  method: 'DELETE',
  headers: { Authorization: `Bearer ${token}`, ...headers }
});

before(async () => {
  config.gatewayApiKey = OPERATOR_KEY;
  config.enableDevSeed = false;
  const app = express();
  app.use(express.json());
  registerAgentRoutes(app);
  server = app.listen(0);
  await new Promise((resolve) => server.once('listening', resolve));
  baseUrl = `http://127.0.0.1:${server.address().port}`;
});

after(() => {
  server?.close();
  config.gatewayApiKey = original.gatewayApiKey;
  config.enableDevSeed = original.enableDevSeed;
  db.agents.clear();
  db.devices.clear();
  db.auditEvents.splice(0, db.auditEvents.length);
});

beforeEach(resetState);

test('operator key can remove an agent and the removal is audited', async () => {
  const response = await removeAgent(OPERATOR_KEY);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { success: true });
  assert.equal(db.agents.has(AGENT_ID), false);

  const event = db.auditEvents.find((entry) => entry.type === 'agent.deleted');
  assert.ok(event, 'expected an agent.deleted audit event');
  assert.equal(event.details.agentId, AGENT_ID);
  assert.equal(event.details.actorType, 'operator');
  assert.equal(Object.hasOwn(event.details, 'deviceId'), false);
});

test('owner device with owner:manage can remove an agent and is named in the audit event', async () => {
  const { token, device } = createDeviceCredential({ devices: db.devices, label: 'Owner phone' });
  assert.ok(device.scopes.includes('owner:manage'));

  const response = await removeAgent(token);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { success: true });
  assert.equal(db.agents.has(AGENT_ID), false);

  const event = db.auditEvents.find((entry) => entry.type === 'agent.deleted');
  assert.ok(event, 'expected an agent.deleted audit event');
  assert.equal(event.details.agentId, AGENT_ID);
  assert.equal(event.details.actorType, 'device');
  assert.equal(event.details.deviceId, device.deviceId);
});

test('device without owner:manage is refused with 403 and the agent is kept', async () => {
  const { token } = createDeviceCredential({
    devices: db.devices,
    label: 'Shared tablet',
    scopes: ['gateway:read', 'chat:write', 'agents:read', 'agents:execute']
  });

  const response = await removeAgent(token);
  assert.equal(response.status, 403);
  assert.deepEqual(await response.json(), { error: 'Owner authorization is required.' });
  assert.equal(db.agents.has(AGENT_ID), true);
  assert.equal(db.auditEvents.some((entry) => entry.type === 'agent.deleted'), false);
});

test('unknown bearer token is refused with 401', async () => {
  const response = await removeAgent('awd_not-a-real-device.secret');
  assert.equal(response.status, 401);
  assert.equal(db.agents.has(AGENT_ID), true);
});

test('owner device is still blocked from an untrusted browser origin', async () => {
  const { token } = createDeviceCredential({ devices: db.devices, label: 'Owner phone' });
  const response = await removeAgent(token, { Origin: 'https://evil.example' });
  assert.equal(response.status, 403);
  assert.equal(db.agents.has(AGENT_ID), true);
});
