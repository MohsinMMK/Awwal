import assert from 'node:assert/strict';
import express from 'express';
import test from 'node:test';
import { createRateLimiters, rateLimitPolicies } from '../middleware/rateLimit.js';

// RFC 9651 top-level list split (no quoted commas in the members we emit).
const listMembers = (value) => String(value || '')
  .split(',')
  .map((item) => item.trim())
  .filter(Boolean);

const startHarness = ({ apiLimit = 5, chatLimit = 2 } = {}) => {
  const { authRateLimiter, chatStreamRateLimiter } = createRateLimiters({ apiLimit, chatLimit, windowMs: 60_000 });
  const app = express();
  app.use((req, _res, next) => {
    req.awwalRequestId = 'req-rate-limit-test';
    next();
  });
  app.use('/api/', authRateLimiter);
  app.get('/api/ping', (_req, res) => res.json({ ok: true }));
  app.get('/api/chat', (req, _res, next) => {
    const deviceId = req.get('x-test-device');
    req.awwalAuth = deviceId ? { type: 'device', deviceId } : { type: 'operator' };
    next();
  }, chatStreamRateLimiter, (_req, res) => res.json({ ok: true }));
  const server = app.listen(0);
  return { server, baseUrl: `http://127.0.0.1:${server.address().port}` };
};

test('successful responses carry draft-8 RateLimit and RateLimit-Policy for the api policy', async () => {
  const { server, baseUrl } = startHarness();
  try {
    const response = await fetch(`${baseUrl}/api/ping`);
    assert.equal(response.status, 200);
    assert.match(response.headers.get('ratelimit'), /^"api"; r=4; t=\d+$/);
    assert.match(response.headers.get('ratelimit-policy'), /^"api"; q=5; w=60; pk=:[A-Za-z0-9+/=]+:$/);
    for (const legacy of ['x-ratelimit-limit', 'x-ratelimit-remaining', 'x-ratelimit-reset', 'ratelimit-limit', 'ratelimit-remaining']) {
      assert.equal(response.headers.get(legacy), null, `${legacy} must not be sent`);
    }
  } finally {
    server.close();
  }
});

test('stacked limiters produce two named list members in each field', async () => {
  const { server, baseUrl } = startHarness();
  try {
    const response = await fetch(`${baseUrl}/api/chat`, { headers: { 'x-test-device': 'device-a' } });
    assert.equal(response.status, 200);
    const limits = listMembers(response.headers.get('ratelimit'));
    const policies = listMembers(response.headers.get('ratelimit-policy'));
    assert.equal(limits.length, 2);
    assert.equal(policies.length, 2);
    assert.match(limits[0], /^"api"; r=\d+; t=\d+$/);
    assert.match(limits[1], /^"chat-stream"; r=1; t=\d+$/);
    assert.match(policies[1], /^"chat-stream"; q=2; w=60; pk=:[A-Za-z0-9+/=]+:$/);
  } finally {
    server.close();
  }
});

test('a blocked request returns 429 with Retry-After, RATE_LIMITED JSON and no-store', async () => {
  const { server, baseUrl } = startHarness({ apiLimit: 1 });
  try {
    assert.equal((await fetch(`${baseUrl}/api/ping`)).status, 200);
    const blocked = await fetch(`${baseUrl}/api/ping`);
    assert.equal(blocked.status, 429);
    const retryAfter = blocked.headers.get('retry-after');
    assert.match(retryAfter, /^\d+$/);
    assert.equal(blocked.headers.get('cache-control'), 'no-store');
    assert.match(blocked.headers.get('ratelimit'), /^"api"; r=0; t=\d+$/);
    const body = await blocked.json();
    assert.equal(body.success, false);
    assert.equal(body.code, 'RATE_LIMITED');
    assert.equal(body.policy, 'api');
    assert.equal(body.retryAfterSeconds, Number(retryAfter));
    assert.equal(body.requestId, 'req-rate-limit-test');
    assert.equal(body.error, `Too many requests. Try again in ${retryAfter} seconds.`);
    assert.equal(blocked.headers.get('x-ratelimit-remaining'), null);
  } finally {
    server.close();
  }
});

test('the chat-stream key is the authenticated principal, not the IP', async () => {
  const { server, baseUrl } = startHarness({ apiLimit: 100, chatLimit: 2 });
  try {
    const call = (device) => fetch(`${baseUrl}/api/chat`, { headers: { 'x-test-device': device } });
    assert.equal((await call('device-a')).status, 200);
    assert.equal((await call('device-a')).status, 200);
    const blocked = await call('device-a');
    assert.equal(blocked.status, 429);
    assert.equal((await blocked.json()).policy, 'chat-stream');
    const other = await call('device-b');
    assert.equal(other.status, 200, 'device B keeps its own quota');
  } finally {
    server.close();
  }
});

test('rate-limit policies are published for status and OpenAPI', () => {
  assert.deepEqual(rateLimitPolicies.map((policy) => policy.name), ['api', 'setup', 'chat-stream']);
  assert.deepEqual(rateLimitPolicies[2], { name: 'chat-stream', limit: 60, windowSeconds: 60, partition: 'principal' });
  assert.deepEqual(rateLimitPolicies[0], { name: 'api', limit: 120, windowSeconds: 900, partition: 'ip' });
});
