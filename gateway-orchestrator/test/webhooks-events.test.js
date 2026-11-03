import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm, stat, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';
import {
  WEBHOOK_EVENT_TYPE_NAMES,
  auditToWebhookEvent,
  eventMatches,
  runFinishedToWebhookEvent,
  validateEventFilter
} from '../lib/webhooks/eventTypes.js';
import { connectWebhookSources } from '../lib/webhooks/sources.js';
import { createFileStore } from '../store/fileStore.js';

test('event filters accept known types or exactly ["*"], 1-16 entries', () => {
  assert.deepEqual(validateEventFilter(['run.completed', 'run.completed', 'device.paired']), ['run.completed', 'device.paired']);
  assert.deepEqual(validateEventFilter(['*']), ['*']);
  assert.equal(validateEventFilter([]), null);
  assert.equal(validateEventFilter(['*', 'run.failed']), null);
  assert.equal(validateEventFilter(['run.exploded']), null);
  assert.equal(validateEventFilter('run.completed'), null);
  assert.equal(validateEventFilter(Array(17).fill('run.failed')), null);
  assert.equal(eventMatches(['*'], 'device.revoked'), true);
  assert.equal(eventMatches(['run.failed'], 'device.revoked'), false);
  assert.deepEqual(WEBHOOK_EVENT_TYPE_NAMES, [
    'run.completed', 'run.failed', 'run.cancelled', 'approval.requested',
    'device.paired', 'device.revoked', 'agent.status_changed', 'webhook.test'
  ]);
});

test('audit events map explicitly to webhook events (anything else emits nothing)', () => {
  const table = [
    [{ type: 'device.paired', details: { deviceId: 'd1', method: 'cloud', accountId: 'acct' } }, { type: 'device.paired', data: { deviceId: 'd1', method: 'cloud' } }],
    [{ type: 'device.paired', details: { deviceId: 'd2', method: 'local_recovery' } }, { type: 'device.paired', data: { deviceId: 'd2', method: 'local_recovery' } }],
    [{ type: 'device.migrated', details: { deviceId: 'd3' } }, { type: 'device.paired', data: { deviceId: 'd3', method: 'migration' } }],
    [{ type: 'device.revoked', details: { deviceId: 'd4' } }, { type: 'device.revoked', data: { deviceId: 'd4' } }],
    [{ type: 'agent.connected', details: { agentId: 'x', endpoint: 'https://secret.example' } }, { type: 'agent.status_changed', data: { agentId: 'x', previousStatus: null, status: 'connected', source: 'registry' } }],
    [{ type: 'agent.connected', details: { agentId: 'hermes', source: 'setup' } }, { type: 'agent.status_changed', data: { agentId: 'hermes', previousStatus: null, status: 'connected', source: 'setup' } }],
    [{ type: 'agent.deleted', details: { agentId: 'x' } }, { type: 'agent.status_changed', data: { agentId: 'x', previousStatus: null, status: 'removed', source: 'registry' } }],
    [{ type: 'agent.claimed', details: { agentId: 'y', tokenId: 't' } }, { type: 'agent.status_changed', data: { agentId: 'y', previousStatus: null, status: 'connected', source: 'registry' } }]
  ];
  for (const [audit, expected] of table) assert.deepEqual(auditToWebhookEvent(audit), expected, audit.type);
  for (const type of ['chat.attachment.uploaded', 'device.recovery_code.created', 'webhook.endpoint.created', 'webhook.endpoint.disabled']) {
    assert.equal(auditToWebhookEvent({ type, details: {} }), null, type);
  }
});

test('run.finished maps completed/failed/cancelled and drops interrupted/abandoned', () => {
  const summary = {
    streamId: 'str_1', runId: 'rpc_1', agentId: 'hermes', sessionId: 's', outcome: 'failed', startedAt: 'a', finishedAt: 'b',
    durationMs: 5, frameCount: 4, errorCode: 'AGENT_STREAM_FAILED', firstTextMs: 2
  };
  assert.deepEqual(runFinishedToWebhookEvent(summary), {
    type: 'run.failed',
    data: { streamId: 'str_1', runId: 'rpc_1', agentId: 'hermes', sessionId: 's', status: 'failed', startedAt: 'a', finishedAt: 'b', durationMs: 5, frameCount: 4, errorCode: 'AGENT_STREAM_FAILED' }
  });
  assert.equal(runFinishedToWebhookEvent({ ...summary, outcome: 'completed', errorCode: null }).type, 'run.completed');
  assert.equal(runFinishedToWebhookEvent({ ...summary, outcome: 'cancelled' }).type, 'run.cancelled');
  assert.equal(runFinishedToWebhookEvent({ ...summary, outcome: 'interrupted' }), null);
  assert.equal(runFinishedToWebhookEvent({ ...summary, outcome: 'abandoned' }), null);
});

test('gateway event sources are deferred into the dispatcher', () => {
  const listeners = new Map();
  const queued = [];
  const deferred = [];
  const unsubscribe = connectWebhookSources({ enqueue: (type, data) => queued.push({ type, data }) }, {
    on: (type, fn) => { listeners.set(type, fn); return () => listeners.delete(type); },
    defer: (fn) => deferred.push(fn)
  });
  listeners.get('run.finished')({ streamId: 's', outcome: 'completed', agentId: 'a', sessionId: 'x' });
  listeners.get('run.finished')({ streamId: 's', outcome: 'abandoned' });
  listeners.get('audit')({ type: 'device.revoked', details: { deviceId: 'd' } });
  listeners.get('approval.requested')({ streamId: 's', runId: 'r', agentId: 'a', sessionId: 'x', approvalId: 'ap', title: 'Approval needed' });
  listeners.get('agent.status_changed')({ agentId: 'hermes', previousStatus: 'connected', status: 'reconnecting', source: 'bridge' });
  assert.equal(queued.length, 0, 'nothing runs synchronously in the producer');
  deferred.forEach((fn) => fn());
  assert.deepEqual(queued.map((item) => item.type), ['run.completed', 'device.revoked', 'approval.requested', 'agent.status_changed']);
  assert.deepEqual(queued[3].data, { agentId: 'hermes', previousStatus: 'connected', status: 'reconnecting', source: 'bridge' });
  unsubscribe();
  assert.equal(listeners.size, 0);
});

const emptyState = () => ({
  pairingTokens: new Map(),
  agents: new Map(),
  auditEvents: [],
  setupCodes: null,
  devices: new Map(),
  usedGrants: new Map(),
  localSetupCodes: new Map(),
  hermesSessionBindings: new Map(),
  webhookEndpoints: new Map(),
  webhookDeliveries: [],
  gatewayIdentity: { gatewayId: '', ownerAccountId: '', enrolledAt: null }
});

test('file store v7 round-trips webhooks, keeps bodies only while retryable, and loads v6 files', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'awwal-webhook-store-'));
  const file = join(directory, 'gateway.json');
  try {
    const store = createFileStore(file);
    const source = emptyState();
    source.webhookEndpoints.set('whe_1', {
      endpointId: 'whe_1', url: 'https://hooks.example/a', description: 'Ops', events: ['*'], enabled: true, disabledReason: null,
      secret: 'whsec_current', previousSecret: 'whsec_old', previousSecretExpiresAt: 2000, createdAt: 1, updatedAt: 2,
      secretRotatedAt: 2, stats: { lastDeliveryAt: 3, lastStatus: 'failed', consecutiveFailures: 1 }
    });
    const delivery = (deliveryId, status) => ({
      deliveryId, endpointId: 'whe_1', messageId: 'msg_1', eventType: 'run.completed', status, attemptCount: 1,
      attempts: [{ attemptedAt: 1, statusCode: 500, durationMs: 3, error: null }], nextAttemptAt: status === 'pending' ? 10 : null,
      createdAt: 1, body: '{"type":"run.completed"}', payloadBytes: 24
    });
    source.webhookDeliveries.push(delivery('whd_p', 'pending'), delivery('whd_f', 'failed'), delivery('whd_s', 'succeeded'));
    await store.persist(source);
    const saved = JSON.parse(await readFile(file, 'utf8'));
    assert.equal(saved.version, 7);
    assert.equal((await stat(file)).mode & 0o777, 0o600);
    assert.equal(saved.webhookDeliveries.find((item) => item.deliveryId === 'whd_s').body, null);

    const restored = emptyState();
    await store.load(restored, { sanitizeCapabilities: (value) => value || [] });
    const endpoint = restored.webhookEndpoints.get('whe_1');
    assert.equal(endpoint.secret, 'whsec_current');
    assert.equal(endpoint.previousSecret, 'whsec_old');
    assert.deepEqual(endpoint.stats, { lastDeliveryAt: 3, lastStatus: 'failed', consecutiveFailures: 1 });
    assert.deepEqual(restored.webhookDeliveries.map((item) => [item.deliveryId, item.body !== null]), [['whd_p', true], ['whd_f', true], ['whd_s', false]]);

    await writeFile(file, JSON.stringify({ version: 6, pairingTokens: [], devices: [] }));
    const legacy = emptyState();
    await store.load(legacy, { sanitizeCapabilities: (value) => value || [] });
    assert.equal(legacy.webhookEndpoints.size, 0);
    assert.deepEqual(legacy.webhookDeliveries, []);
  } finally {
    await rm(directory, { recursive: true, force: true });
  }
});
