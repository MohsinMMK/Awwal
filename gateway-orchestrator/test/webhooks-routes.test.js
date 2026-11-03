import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import crypto from 'node:crypto';
import express from 'express';
import http from 'node:http';
import { after, before, test } from 'node:test';
import { createDeviceCredential } from '../lib/deviceCredentials.js';
import { db } from '../lib/sharedState.js';
import { createWebhookDispatcher } from '../lib/webhooks/dispatcher.js';
import { registerWebhookRoutes } from '../routes/webhooks.js';

const PORT = 3332;
const BASE_URL = `http://127.0.0.1:${PORT}`;
const API_KEY = 'webhooks-routes-test-key';
const operator = { Authorization: `Bearer ${API_KEY}`, 'Content-Type': 'application/json' };
let gateway;
let receiver;
let receiverUrl;
const received = [];

const verify = ({ secret, headers, body }) => {
  const key = Buffer.from(String(secret).replace(/^whsec_/, ''), 'base64');
  const expected = crypto.createHmac('sha256', key)
    .update(`${headers['webhook-id']}.${headers['webhook-timestamp']}.${body}`)
    .digest();
  return String(headers['webhook-signature'] || '').split(' ').some((entry) => {
    const [version, signature] = entry.split(',');
    const provided = Buffer.from(signature || '', 'base64');
    return version === 'v1' && provided.length === expected.length && crypto.timingSafeEqual(provided, expected);
  });
};

const waitFor = async (predicate, timeoutMs = 8000) => {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const found = predicate();
    if (found) return found;
    await new Promise((resolve) => setTimeout(resolve, 50));
  }
  throw new Error('Timed out waiting for a webhook delivery.');
};

const deepScanForSecrets = (value, path = '$') => {
  if (Array.isArray(value)) return value.flatMap((item, index) => deepScanForSecrets(item, `${path}[${index}]`));
  if (value && typeof value === 'object') {
    return Object.entries(value).flatMap(([key, item]) => [
      // `secretRotatedAt` is the documented rotation timestamp, not secret material.
      ...(/secret/i.test(key) && key !== 'secretRotatedAt' ? [`${path}.${key}`] : []),
      ...deepScanForSecrets(item, `${path}.${key}`)
    ]);
  }
  return typeof value === 'string' && value.includes('whsec_') ? [path] : [];
};

before(async () => {
  receiver = http.createServer((req, res) => {
    let body = '';
    req.on('data', (chunk) => { body += chunk; });
    req.on('end', () => {
      received.push({ headers: req.headers, body, json: JSON.parse(body) });
      res.writeHead(204);
      res.end();
    });
  });
  await new Promise((resolve) => receiver.listen(0, '127.0.0.1', resolve));
  receiverUrl = `http://127.0.0.1:${receiver.address().port}/awwal-hook`;

  gateway = spawn(process.execPath, ['server.js'], {
    cwd: new URL('..', import.meta.url),
    env: {
      ...process.env,
      PORT: String(PORT),
      NODE_ENV: 'development',
      ENABLE_MOCK_AGENTS: 'true',
      ENABLE_DEV_SEED: 'true',
      GATEWAY_API_KEY: API_KEY,
      AWWAL_GATEWAY_DATA_FILE: `/tmp/awwal-webhooks-routes-${process.pid}.json`,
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
  throw new Error('Webhook test gateway did not start in time.');
});

after(async () => {
  if (gateway) {
    const stopped = new Promise((resolve) => gateway.once('exit', resolve));
    gateway.kill();
    await stopped;
  }
  receiver?.close();
});

const api = (path, { method = 'GET', body, headers = operator } = {}) => fetch(`${BASE_URL}${path}`, {
  method,
  headers,
  ...(body !== undefined ? { body: JSON.stringify(body) } : {})
});

let created;

test('auth, origin and validation guard the owner automation routes', async () => {
  assert.equal((await fetch(`${BASE_URL}/api/webhooks/endpoints`)).status, 401);
  const evil = await api('/api/webhooks/endpoints', {
    method: 'POST',
    headers: { ...operator, Origin: 'https://evil.example' },
    body: { url: receiverUrl, events: ['*'] }
  });
  assert.equal(evil.status, 403);
  const badUrl = await api('/api/webhooks/endpoints', { method: 'POST', body: { url: 'ftp://x.example', events: ['*'] } });
  assert.equal(badUrl.status, 400);
  const badUrlBody = await badUrl.json();
  assert.equal(badUrlBody.code, 'WEBHOOK_URL_INVALID');
  assert.match(badUrlBody.error, /must use http or https/);
  const badEvents = await api('/api/webhooks/endpoints', { method: 'POST', body: { url: receiverUrl, events: ['nope'] } });
  assert.equal((await badEvents.json()).code, 'WEBHOOK_EVENTS_INVALID');
  const types = await (await api('/api/webhooks/event-types')).json();
  assert.ok(types.eventTypes.some((entry) => entry.type === 'run.completed' && entry.description));
});

test('create returns the secret once; reads never contain secret material', async () => {
  const response = await api('/api/webhooks/endpoints', {
    method: 'POST',
    body: { url: receiverUrl, description: 'Test receiver', events: ['*'] }
  });
  assert.equal(response.status, 201);
  assert.equal(response.headers.get('cache-control'), 'no-store');
  created = await response.json();
  assert.match(created.secret, /^whsec_/);
  assert.match(created.endpoint.endpointId, /^whe_/);
  assert.equal(created.endpoint.enabled, true);
  assert.deepEqual(deepScanForSecrets(created.endpoint), []);

  const list = await (await api('/api/webhooks/endpoints')).json();
  assert.equal(list.endpoints.length, 1);
  assert.deepEqual(deepScanForSecrets(list), []);
  const single = await (await api(`/api/webhooks/endpoints/${created.endpoint.endpointId}`)).json();
  assert.deepEqual(deepScanForSecrets(single), []);
  assert.equal((await api('/api/webhooks/endpoints/whe_missing')).status, 404);
});

test('a test event is delivered with a signature that verifies with the returned secret', async () => {
  assert.ok(created, 'depends on create');
  const queued = await api(`/api/webhooks/endpoints/${created.endpoint.endpointId}/test`, { method: 'POST', body: {} });
  assert.equal(queued.status, 202);
  const { deliveryId, messageId } = await queued.json();
  const delivery = await waitFor(() => received.find((item) => item.headers['webhook-id'] === messageId));
  assert.equal(delivery.json.type, 'webhook.test');
  assert.equal(delivery.json.data.endpointId, created.endpoint.endpointId);
  assert.equal(delivery.headers['user-agent'], 'Awwal-Gateway-Webhooks/1');
  assert.match(delivery.headers['webhook-timestamp'], /^\d+$/);
  assert.equal(delivery.headers['webhook-signature'].split(' ').length, 1);
  assert.equal(verify({ secret: created.secret, headers: delivery.headers, body: delivery.body }), true);

  let entry = null;
  for (let attempt = 0; attempt < 40 && entry?.status !== 'succeeded'; attempt += 1) {
    if (attempt) await new Promise((resolve) => setTimeout(resolve, 50));
    const log = await (await api(`/api/webhooks/endpoints/${created.endpoint.endpointId}/deliveries?limit=5`)).json();
    entry = log.deliveries.find((item) => item.deliveryId === deliveryId);
  }
  assert.equal(entry.status, 'succeeded');
  assert.equal(entry.attemptCount, 1);
  assert.equal(entry.attempts[0].statusCode, 204);
  assert.equal(entry.messageId, messageId);
  const retry = await api(`/api/webhooks/deliveries/${deliveryId}/retry`, { method: 'POST', body: {} });
  assert.equal(retry.status, 409);
  assert.equal((await retry.json()).code, 'WEBHOOK_DELIVERY_NOT_RETRYABLE');
  assert.equal((await api('/api/webhooks/deliveries/whd_missing/retry', { method: 'POST', body: {} })).status, 404);
});

test('rotation signs with both the new and the previous secret', async () => {
  assert.ok(created, 'depends on create');
  const rotated = await (await api(`/api/webhooks/endpoints/${created.endpoint.endpointId}/rotate-secret`, { method: 'POST', body: {} })).json();
  assert.match(rotated.secret, /^whsec_/);
  assert.notEqual(rotated.secret, created.secret);
  assert.ok(rotated.endpoint.secretRotatedAt);
  assert.deepEqual(deepScanForSecrets(rotated.endpoint), []);
  const { messageId } = await (await api(`/api/webhooks/endpoints/${created.endpoint.endpointId}/test`, { method: 'POST', body: {} })).json();
  const delivery = await waitFor(() => received.find((item) => item.headers['webhook-id'] === messageId));
  assert.equal(delivery.headers['webhook-signature'].split(' ').length, 2);
  assert.equal(verify({ secret: rotated.secret, headers: delivery.headers, body: delivery.body }), true);
  assert.equal(verify({ secret: created.secret, headers: delivery.headers, body: delivery.body }), true);
  created.secret = rotated.secret;
});

test('chat runs and local pairing produce run.completed and device.paired', async () => {
  assert.ok(created, 'depends on create');
  const chat = await fetch(`${BASE_URL}/api/chat/stream`, {
    method: 'POST',
    headers: { ...operator, Accept: 'text/event-stream' },
    body: JSON.stringify({ prompt: 'hi', agentId: 'hermes', sessionId: 'hooks' })
  });
  const streamId = chat.headers.get('awwal-stream-id');
  await chat.text();
  const run = await waitFor(() => received.find((item) => item.json.type === 'run.completed' && item.json.data.streamId === streamId));
  assert.equal(run.json.data.status, 'completed');
  assert.equal(run.json.data.agentId, 'hermes');
  assert.equal(run.json.data.sessionId, 'hooks');
  assert.ok(Number.isInteger(run.json.data.frameCount));
  assert.equal(run.body.includes('Hermes'), false, 'thin payload: no response text');
  assert.equal(verify({ secret: created.secret, headers: run.headers, body: run.body }), true);

  const code = await (await api('/api/setup/local-codes', { method: 'POST', body: { label: 'hook phone' } })).json();
  const deviceId = crypto.randomUUID();
  const exchanged = await fetch(`${BASE_URL}/api/setup/local-exchange`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ code: code.code, deviceId })
  });
  assert.equal(exchanged.status, 201);
  const paired = await waitFor(() => received.find((item) => item.json.type === 'device.paired' && item.json.data.deviceId === deviceId));
  assert.deepEqual(Object.keys(paired.json.data).sort(), ['deviceId', 'gatewayId', 'method']);
  assert.equal(paired.json.data.method, 'local_recovery');
});

test('patch keeps the url immutable, delete removes the endpoint', async () => {
  assert.ok(created, 'depends on create');
  const path = `/api/webhooks/endpoints/${created.endpoint.endpointId}`;
  const immutable = await api(path, { method: 'PATCH', body: { url: 'https://other.example/' } });
  assert.equal(immutable.status, 400);
  assert.equal((await immutable.json()).code, 'WEBHOOK_URL_IMMUTABLE');
  const patched = await (await api(path, { method: 'PATCH', body: { description: 'Renamed', events: ['run.failed'], enabled: false } })).json();
  assert.equal(patched.endpoint.description, 'Renamed');
  assert.deepEqual(patched.endpoint.events, ['run.failed']);
  assert.equal(patched.endpoint.enabled, false);
  assert.equal((await api(path, { method: 'DELETE' })).status, 200);
  assert.equal((await api(path)).status, 404);
});

test('a device token without owner:manage gets 403', async () => {
  const app = express();
  app.use(express.json());
  const dispatcher = createWebhookDispatcher({ db: { webhookEndpoints: new Map(), webhookDeliveries: [] }, config: { enabled: true } });
  registerWebhookRoutes(app, { dispatcher, config: { enabled: true }, recordAuditEvent: () => {} });
  const { token, device } = createDeviceCredential({ devices: db.devices, scopes: ['chat:write', 'gateway:read'] });
  const server = app.listen(0);
  try {
    const response = await fetch(`http://127.0.0.1:${server.address().port}/api/webhooks/endpoints`, {
      headers: { Authorization: `Bearer ${token}` }
    });
    assert.equal(response.status, 403);
  } finally {
    server.close();
    db.devices.delete(device.deviceId);
  }
});

test('disabled webhooks answer 503 WEBHOOKS_DISABLED with Retry-After', async () => {
  const app = express();
  registerWebhookRoutes(app, {
    dispatcher: createWebhookDispatcher({ db: { webhookEndpoints: new Map(), webhookDeliveries: [] }, config: { enabled: false } }),
    config: { enabled: false },
    requireOwner: (_req, _res, next) => next()
  });
  const server = app.listen(0);
  try {
    const response = await fetch(`http://127.0.0.1:${server.address().port}/api/webhooks/endpoints`);
    assert.equal(response.status, 503);
    assert.equal(response.headers.get('retry-after'), '300');
    assert.equal((await response.json()).code, 'WEBHOOKS_DISABLED');
  } finally {
    server.close();
  }
});
