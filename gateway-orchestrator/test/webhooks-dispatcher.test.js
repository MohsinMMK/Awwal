import assert from 'node:assert/strict';
import { mock, test } from 'node:test';
import {
  MAX_DELIVERY_LOG,
  RETRY_SCHEDULE_MS,
  createWebhookDispatcher,
  publicDelivery,
  publicEndpoint
} from '../lib/webhooks/dispatcher.js';

const flush = async () => {
  for (let index = 0; index < 25; index += 1) await Promise.resolve();
};

const harness = ({ responses = () => ({ statusCode: 204 }), config = {}, db } = {}) => {
  const state = db || { webhookEndpoints: new Map(), webhookDeliveries: [] };
  const calls = [];
  const audits = [];
  let persisted = 0;
  const dispatcher = createWebhookDispatcher({
    db: state,
    persist: async () => { persisted += 1; },
    now: () => Date.now(),
    random: () => 0.5, // jitter factor exactly 1.0
    gatewayId: () => 'gw-test',
    recordAudit: (type, details) => audits.push({ type, details }),
    config: { enabled: true, maxAttempts: 8, timeoutMs: 1000, ...config },
    deliver: async (request) => {
      calls.push({ ...request, at: Date.now() });
      const response = await responses(request, calls.length);
      if (response instanceof Error) throw response;
      return { durationMs: 3, retryAfterSeconds: null, ...response };
    }
  });
  return { dispatcher, db: state, calls, audits, persisted: () => persisted };
};

const withTimers = async (fn) => {
  mock.timers.enable({ apis: ['setTimeout', 'Date'], now: 1_800_000_000_000 });
  try {
    await fn();
  } finally {
    mock.timers.reset();
  }
};

const advance = async (ms) => {
  mock.timers.tick(ms);
  await flush();
};

test('enqueue fans out to matching enabled endpoints only, sharing one message id', () => withTimers(async () => {
  const { dispatcher, calls } = harness();
  const a = dispatcher.createEndpoint({ url: 'https://a.example/hook', events: ['run.completed'] }).endpoint;
  dispatcher.createEndpoint({ url: 'https://b.example/hook', events: ['device.paired'] });
  const c = dispatcher.createEndpoint({ url: 'https://c.example/hook', events: ['*'] }).endpoint;
  const disabled = dispatcher.createEndpoint({ url: 'https://d.example/hook', events: ['*'] }).endpoint;
  dispatcher.updateEndpoint(disabled.endpointId, { enabled: false });
  dispatcher.start();
  const queued = dispatcher.enqueue('run.completed', { streamId: 'str_1' });
  assert.equal(queued.deliveryIds.length, 2);
  await advance(0);
  assert.deepEqual(calls.map((call) => call.url).sort(), [a.url, c.url].sort());
  assert.equal(new Set(calls.map((call) => call.headers['webhook-id'])).size, 1);
  const body = JSON.parse(calls[0].body);
  assert.equal(body.type, 'run.completed');
  assert.equal(body.data.gatewayId, 'gw-test');
  assert.equal(body.data.streamId, 'str_1');
  assert.ok(Date.parse(body.timestamp));
  assert.equal(dispatcher.enqueue('webhook.test', {}), null, '"*" never matches webhook.test');
  await dispatcher.stop();
}));

test('retries keep the webhook-id, re-sign with a fresh timestamp and follow the schedule', () => withTimers(async () => {
  const { dispatcher, calls, db } = harness({ responses: () => ({ statusCode: 500 }) });
  dispatcher.createEndpoint({ url: 'https://a.example/hook', events: ['run.failed'] });
  dispatcher.start();
  dispatcher.enqueue('run.failed', {});
  const start = Date.now();
  await advance(0);
  for (const delay of RETRY_SCHEDULE_MS.slice(1)) await advance(delay);
  await advance(RETRY_SCHEDULE_MS.at(-1) * 2);
  assert.equal(calls.length, 8, 'maxAttempts');
  const offsets = calls.map((call) => call.at - start);
  let expected = 0;
  const expectedOffsets = RETRY_SCHEDULE_MS.map((delay) => { expected += delay; return expected; });
  assert.deepEqual(offsets, expectedOffsets);
  assert.equal(new Set(calls.map((call) => call.headers['webhook-id'])).size, 1);
  assert.equal(new Set(calls.map((call) => call.headers['webhook-timestamp'])).size, 8, 'fresh timestamp each attempt');
  assert.equal(new Set(calls.map((call) => call.headers['webhook-signature'])).size, 8);
  const [delivery] = db.webhookDeliveries;
  assert.equal(delivery.status, 'failed');
  assert.equal(delivery.attemptCount, 8);
  assert.ok(delivery.body, 'failed deliveries keep the body for a manual retry');
  await dispatcher.stop();
}));

test('Retry-After on 429/502/503/504 raises the next delay', () => withTimers(async () => {
  const { dispatcher, calls } = harness({
    responses: (_request, count) => (count === 1 ? { statusCode: 503, retryAfterSeconds: 600 } : { statusCode: 200 })
  });
  dispatcher.createEndpoint({ url: 'https://a.example/hook', events: ['run.failed'] });
  dispatcher.start();
  dispatcher.enqueue('run.failed', {});
  await advance(0);
  await advance(5_000);
  assert.equal(calls.length, 1, 'the scheduled 5 s retry waits for Retry-After');
  await advance(595_000);
  assert.equal(calls.length, 2);
  await dispatcher.stop();
}));

test('410 disables the endpoint and fails its pending deliveries; 3xx is a retried failure', () => withTimers(async () => {
  const { dispatcher, calls, db, audits } = harness({
    responses: (request) => (request.url.includes('gone') ? { statusCode: 410 } : { statusCode: 301 })
  });
  const gone = dispatcher.createEndpoint({ url: 'https://gone.example/hook', events: ['*'] }).endpoint;
  const moved = dispatcher.createEndpoint({ url: 'https://moved.example/hook', events: ['*'] }).endpoint;
  dispatcher.start();
  dispatcher.enqueue('device.paired', { deviceId: 'd1' });
  dispatcher.enqueue('device.revoked', { deviceId: 'd1' });
  await advance(0);
  await advance(0);
  assert.equal(gone.enabled, false);
  assert.equal(gone.disabledReason, 'gone');
  assert.ok(audits.some((audit) => audit.type === 'webhook.endpoint.disabled' && audit.details.reason === 'gone'));
  const goneDeliveries = db.webhookDeliveries.filter((delivery) => delivery.endpointId === gone.endpointId);
  assert.ok(goneDeliveries.every((delivery) => delivery.status === 'failed'));
  const movedFirst = db.webhookDeliveries.find((delivery) => delivery.endpointId === moved.endpointId);
  assert.equal(movedFirst.attempts[0].statusCode, 301);
  assert.equal(movedFirst.status, 'pending', '3xx is retried');
  assert.equal(calls.filter((call) => call.url.includes('gone')).length, 1);
  await dispatcher.stop();
}));

test('an endpoint is auto-disabled after 10 consecutive failed messages', () => withTimers(async () => {
  const { dispatcher, audits } = harness({ responses: () => new Error('boom'), config: { maxAttempts: 1 } });
  const endpoint = dispatcher.createEndpoint({ url: 'https://a.example/hook', events: ['run.failed'] }).endpoint;
  dispatcher.start();
  for (let index = 0; index < 9; index += 1) {
    dispatcher.enqueue('run.failed', {});
    await advance(0);
  }
  assert.equal(endpoint.enabled, true);
  assert.equal(endpoint.stats.consecutiveFailures, 9);
  dispatcher.enqueue('run.failed', {});
  await advance(0);
  assert.equal(endpoint.enabled, false);
  assert.equal(endpoint.disabledReason, 'consecutive_failures');
  assert.ok(audits.some((audit) => audit.type === 'webhook.endpoint.disabled' && audit.details.reason === 'consecutive_failures'));
  assert.equal(dispatcher.summary().autoDisabledEndpoints, 1);
  assert.equal(dispatcher.enqueue('run.failed', {}), null);
  await dispatcher.stop();
}));

test('stop() persists pending deliveries and a restart resumes them', () => withTimers(async () => {
  let up = false;
  const first = harness({ responses: () => (up ? { statusCode: 200 } : { statusCode: 500 }) });
  first.dispatcher.createEndpoint({ url: 'https://a.example/hook', events: ['run.failed'] });
  first.dispatcher.start();
  first.dispatcher.enqueue('run.failed', {});
  await advance(0);
  await first.dispatcher.stop();
  assert.ok(first.persisted() >= 1);
  const [delivery] = first.db.webhookDeliveries;
  assert.equal(delivery.status, 'pending');
  delivery.status = 'delivering'; // simulate a crash mid-attempt

  up = true;
  const second = harness({ db: first.db, responses: () => ({ statusCode: 200 }) });
  second.dispatcher.start();
  assert.equal(delivery.status, 'pending', 'delivering records become pending on start');
  await advance(5_000);
  assert.equal(second.calls.length, 1);
  assert.equal(delivery.status, 'succeeded');
  assert.equal(delivery.body, null, 'body pruned on success');
  assert.equal(delivery.attemptCount, 2);
  await second.dispatcher.stop();
}));

test('the delivery log is bounded to 500 and a deleted endpoint discards in-flight results', () => withTimers(async () => {
  let release;
  const { dispatcher, db } = harness({
    responses: (request) => (request.url.includes('slow') ? new Promise((resolve) => { release = resolve; }) : { statusCode: 200 })
  });
  dispatcher.createEndpoint({ url: 'https://a.example/hook', events: ['run.completed'] });
  dispatcher.start();
  for (let index = 0; index < MAX_DELIVERY_LOG + 25; index += 1) dispatcher.enqueue('run.completed', { index });
  assert.ok(db.webhookDeliveries.length <= MAX_DELIVERY_LOG);
  for (let index = 0; index < 600; index += 1) await advance(0);

  const slow = dispatcher.createEndpoint({ url: 'https://slow.example/hook', events: ['device.paired'] }).endpoint;
  dispatcher.enqueue('device.paired', {});
  await advance(0);
  assert.equal(dispatcher.deleteEndpoint(slow.endpointId), true);
  release({ statusCode: 200, durationMs: 1 });
  await flush();
  const slowDelivery = db.webhookDeliveries.find((delivery) => delivery.endpointId === slow.endpointId);
  assert.equal(slowDelivery.status, 'dropped');
  assert.equal(slowDelivery.attemptCount, 0);
  await dispatcher.stop();
}));

test('manual retry, rotation signatures, test events and public shapes', () => withTimers(async () => {
  let fail = true;
  const { dispatcher, calls } = harness({ responses: () => ({ statusCode: fail ? 500 : 200 }), config: { maxAttempts: 1 } });
  const { endpoint, secret } = dispatcher.createEndpoint({ url: 'https://a.example/hook', description: 'Ops', events: ['*'] });
  assert.match(secret, /^whsec_/);
  dispatcher.start();
  const test1 = dispatcher.sendTest(endpoint.endpointId);
  await advance(0);
  const failed = dispatcher.listDeliveries(endpoint.endpointId)[0];
  assert.equal(failed.status, 'failed');
  fail = false;
  dispatcher.rotateSecret(endpoint.endpointId);
  assert.deepEqual(dispatcher.retryDelivery(test1.deliveryId), { deliveryId: test1.deliveryId });
  await advance(0);
  assert.equal(failed.status, 'succeeded');
  assert.equal(calls.at(-1).headers['webhook-signature'].split(' ').length, 2, 'old and new secret during rotation');
  assert.throws(() => dispatcher.retryDelivery(test1.deliveryId), /cannot be retried/);
  assert.equal(JSON.parse(calls[0].body).data.message, 'Test event from Awwal Gateway');

  const shape = publicEndpoint(endpoint);
  assert.deepEqual(Object.keys(shape).sort(), ['createdAt', 'description', 'disabledReason', 'enabled', 'endpointId', 'events', 'secretRotatedAt', 'stats', 'updatedAt', 'url']);
  assert.equal(JSON.stringify(shape).includes('whsec_'), false);
  const delivery = publicDelivery(failed);
  assert.deepEqual(Object.keys(delivery).sort(), ['attemptCount', 'attempts', 'createdAt', 'deliveryId', 'endpointId', 'eventType', 'messageId', 'nextAttemptAt', 'payloadBytes', 'status']);
  assert.equal(JSON.stringify(delivery).includes('Test event'), false, 'bodies never leave the gateway');
  await dispatcher.stop();
}));

test('a disabled dispatcher enqueues nothing', () => {
  const { dispatcher } = harness({ config: { enabled: false } });
  assert.equal(dispatcher.enqueue('run.completed', {}), null);
  assert.deepEqual(dispatcher.summary(), {
    enabled: false, endpoints: 0, enabledEndpoints: 0, pendingDeliveries: 0, failedDeliveries24h: 0, lastDeliveryAt: null, autoDisabledEndpoints: 0
  });
});

test('a due delivery does not spin the timer while every slot is busy', async () => {
  const endpoints = new Map();
  let timersSet = 0;
  const releases = [];
  const dispatcher = createWebhookDispatcher({
    db: { webhookEndpoints: endpoints, webhookDeliveries: [] },
    persist: async () => {},
    gatewayId: () => 'gw-test',
    recordAudit: () => {},
    config: { enabled: true, maxAttempts: 8, timeoutMs: 1000 },
    deliver: () => new Promise((resolve) => { releases.push(() => resolve({ statusCode: 204, durationMs: 1, retryAfterSeconds: null })); }),
    setTimer: (callback, delay) => { timersSet += 1; return setTimeout(callback, delay); }
  });
  for (let index = 0; index < 5; index += 1) {
    dispatcher.createEndpoint({ url: `https://slow-${index}.example/hook`, events: ['run.failed'] });
  }
  dispatcher.start();
  dispatcher.enqueue('run.failed', {});
  await new Promise((resolve) => setTimeout(resolve, 60));
  assert.equal(releases.length, 4, 'all four slots are busy');
  assert.ok(timersSet < 10, `timer set ${timersSet} times`);
  releases.shift()();
  await new Promise((resolve) => setTimeout(resolve, 60));
  assert.equal(releases.length, 4, 'the freed slot delivers the fifth message');
  releases.forEach((release) => release());
  await dispatcher.stop();
});
