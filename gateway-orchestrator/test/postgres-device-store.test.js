import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import test from 'node:test';
import { createDeviceCredential } from '../lib/deviceCredentials.js';
import { createPostgresStore } from '../store/postgresStore.js';

const databaseUrl = process.env.TEST_GATEWAY_DATABASE_URL || '';

const state = () => ({
  pairingTokens: new Map(),
  agents: new Map(),
  auditEvents: [],
  setupCodes: new Map(),
  devices: new Map(),
  usedGrants: new Map(),
  localSetupCodes: new Map(),
  hermesSessionBindings: new Map(),
  webhookEndpoints: new Map(),
  webhookDeliveries: [],
  gatewayIdentity: { gatewayId: '', ownerAccountId: '', enrolledAt: null }
});

test('Postgres persists only device and recovery hashes', {
  skip: !databaseUrl
}, async () => {
  const store = createPostgresStore(databaseUrl);
  await store.init();
  const source = state();
  const ownerAccountId = crypto.randomUUID();
  const gatewayId = crypto.randomUUID();
  const credential = createDeviceCredential({
    devices: source.devices,
    accountId: ownerAccountId,
    scopes: ['gateway:read', 'chat:write']
  });
  const codeHash = crypto.randomBytes(32).toString('hex');
  const localCodeHash = crypto.randomBytes(32).toString('hex');
  const grantId = crypto.randomUUID();
  source.setupCodes.set(codeHash, {
    codeHash,
    gatewayUrl: 'https://agent.example.com',
    label: 'Awwal setup device',
    agentId: 'hermes',
    expiresAt: Date.now() + 60_000
  });
  source.localSetupCodes.set(localCodeHash, {
    codeHash: localCodeHash,
    gatewayUrl: 'https://agent.example.com',
    label: 'Recovery device',
    expiresAt: Date.now() + 60_000
  });
  source.usedGrants.set(grantId, Date.now() + 60_000);
  source.hermesSessionBindings.set('phone-alias', {
    aliasId: 'phone-alias',
    storedSessionId: 'stored-native-session',
    liveSessionId: 'live-native-session',
    title: 'Native Hermes',
    source: 'desktop',
    connectionState: 'connected',
    parentSessionId: 'parent-session',
    createdAt: Date.now(),
    updatedAt: Date.now()
  });
  Object.assign(source.gatewayIdentity, { gatewayId, ownerAccountId, enrolledAt: new Date().toISOString() });
  const endpointId = `whe_${crypto.randomBytes(8).toString('hex')}`;
  source.webhookEndpoints.set(endpointId, {
    endpointId,
    url: 'https://hooks.example.com/awwal',
    description: 'Ops',
    events: ['run.completed'],
    enabled: true,
    disabledReason: null,
    secret: 'whsec_current',
    previousSecret: 'whsec_previous',
    previousSecretExpiresAt: Date.now() + 60_000,
    createdAt: Date.now(),
    updatedAt: Date.now(),
    secretRotatedAt: Date.now(),
    stats: { lastDeliveryAt: null, lastStatus: null, consecutiveFailures: 2 }
  });
  const pendingId = `whd_${crypto.randomBytes(8).toString('hex')}`;
  const succeededId = `whd_${crypto.randomBytes(8).toString('hex')}`;
  for (const [deliveryId, status] of [[pendingId, 'pending'], [succeededId, 'succeeded']]) {
    source.webhookDeliveries.push({
      deliveryId,
      endpointId,
      messageId: 'msg_test',
      eventType: 'run.completed',
      status,
      attemptCount: 1,
      attempts: [{ attemptedAt: Date.now(), statusCode: 500, durationMs: 4, error: null }],
      nextAttemptAt: status === 'pending' ? Date.now() + 5000 : null,
      createdAt: Date.now(),
      body: '{"type":"run.completed"}',
      payloadBytes: 24
    });
  }

  try {
    await store.persist(source);
    const restored = state();
    await store.load(restored, { sanitizeCapabilities: (value) => value || [] });
    const device = restored.devices.get(credential.device.deviceId);
    assert.equal(device.secretHash.length, 64);
    assert.equal(JSON.stringify(device).includes(credential.token), false);
    assert.ok(restored.setupCodes.has(codeHash));
    assert.ok(restored.localSetupCodes.has(localCodeHash));
    assert.ok(restored.usedGrants.has(grantId));
    assert.equal(restored.hermesSessionBindings.get('phone-alias').source, 'desktop');
    assert.equal(restored.hermesSessionBindings.get('phone-alias').connectionState, 'connected');
    assert.equal(restored.hermesSessionBindings.get('phone-alias').parentSessionId, 'parent-session');
    assert.equal(restored.gatewayIdentity.gatewayId, gatewayId);
    assert.equal(restored.gatewayIdentity.ownerAccountId, ownerAccountId);
    const endpoint = restored.webhookEndpoints.get(endpointId);
    assert.equal(endpoint.secret, 'whsec_current');
    assert.equal(endpoint.previousSecret, 'whsec_previous');
    assert.deepEqual(endpoint.events, ['run.completed']);
    assert.equal(endpoint.stats.consecutiveFailures, 2);
    const pending = restored.webhookDeliveries.find((item) => item.deliveryId === pendingId);
    const succeeded = restored.webhookDeliveries.find((item) => item.deliveryId === succeededId);
    assert.equal(pending.body, '{"type":"run.completed"}');
    assert.equal(typeof pending.nextAttemptAt, 'number');
    assert.equal(succeeded.body, null, 'bodies are pruned once a delivery succeeded');
  } finally {
    await store.close();
  }
});
