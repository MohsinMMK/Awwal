import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import test from 'node:test';
import { decodeSecret, generateSecret, newMessageId, signatureFor, signatureHeader } from '../lib/webhooks/signing.js';

/** Test-local reference verifier (Standard Webhooks algorithm, constant-time compare, 5 min tolerance). */
const verifyStandardWebhook = ({ secret, headers, body, nowSeconds = Math.floor(Date.now() / 1000) }) => {
  const msgId = headers['webhook-id'];
  const timestamp = Number(headers['webhook-timestamp']);
  if (!msgId || !Number.isInteger(timestamp) || Math.abs(nowSeconds - timestamp) > 300) return false;
  const key = Buffer.from(String(secret).replace(/^whsec_/, ''), 'base64');
  const expected = crypto.createHmac('sha256', key).update(`${msgId}.${timestamp}.${body}`).digest();
  return String(headers['webhook-signature'] || '').split(' ').some((entry) => {
    const [version, signature] = entry.split(',');
    if (version !== 'v1' || !signature) return false;
    const provided = Buffer.from(signature, 'base64');
    return provided.length === expected.length && crypto.timingSafeEqual(provided, expected);
  });
};

test('official Standard Webhooks known-answer vector', () => {
  // standard-webhooks/libraries/javascript/src/webhook.test.ts
  const signature = signatureFor({
    secret: 'whsec_MfKQ9r8GKYqrTwjUPD8ILPZIo2LaLaSw',
    msgId: 'msg_p5jXN8AQM9LWM0D4loKWxJek',
    timestamp: 1614265330,
    body: '{"test": 2432232314}'
  });
  assert.equal(signature, 'v1,g0hM9SsE+OTPJTGt/tmIKtSyZlE3uFJELVlNIOLJ1OE=');
});

test('generated secrets are whsec_ + base64 of 32 random bytes', () => {
  const secret = generateSecret();
  assert.match(secret, /^whsec_[A-Za-z0-9+/]+={0,2}$/);
  assert.equal(decodeSecret(secret).length, 32);
  assert.notEqual(generateSecret(), secret);
  assert.match(newMessageId(), /^msg_[A-Za-z0-9_-]{22}$/);
});

test('dual signatures during rotation are space separated and both verify', () => {
  const current = generateSecret();
  const previous = generateSecret();
  const body = '{"type":"webhook.test"}';
  const timestamp = Math.floor(Date.now() / 1000);
  const header = signatureHeader([current, previous], { msgId: 'msg_1', timestamp, body });
  const entries = header.split(' ');
  assert.equal(entries.length, 2);
  assert.ok(entries.every((entry) => entry.startsWith('v1,')));
  const headers = { 'webhook-id': 'msg_1', 'webhook-timestamp': String(timestamp), 'webhook-signature': header };
  assert.equal(verifyStandardWebhook({ secret: current, headers, body }), true);
  assert.equal(verifyStandardWebhook({ secret: previous, headers, body }), true);
  assert.equal(verifyStandardWebhook({ secret: generateSecret(), headers, body }), false);
});

test('a tampered body or stale timestamp fails reference verification', () => {
  const secret = generateSecret();
  const body = '{"type":"run.completed","data":{"durationMs":5}}';
  const timestamp = Math.floor(Date.now() / 1000);
  const headers = {
    'webhook-id': 'msg_2',
    'webhook-timestamp': String(timestamp),
    'webhook-signature': signatureHeader([secret], { msgId: 'msg_2', timestamp, body })
  };
  assert.equal(verifyStandardWebhook({ secret, headers, body }), true);
  assert.equal(verifyStandardWebhook({ secret, headers, body: body.replace('5', '6') }), false);
  assert.equal(verifyStandardWebhook({ secret, headers, body, nowSeconds: timestamp + 301 }), false);
});
