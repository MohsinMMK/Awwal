import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import express from 'express';
import test from 'node:test';
import {
  authenticateDeviceToken,
  createDeviceCredential,
  createLocalRecoveryCode,
  consumeLocalRecoveryCode
} from '../lib/deviceCredentials.js';
import { createPairingGrantVerifier } from '../lib/pairingGrantVerifier.js';
import { db } from '../lib/sharedState.js';
import { registerAgentRoutes } from '../routes/agents.js';
import { registerDeviceRoutes } from '../routes/devices.js';

const resetDeviceState = () => {
  db.devices.clear();
  db.usedGrants.clear();
  db.localSetupCodes.clear();
  db.auditEvents.splice(0, db.auditEvents.length);
  db.gatewayIdentity.gatewayId = '';
  db.gatewayIdentity.ownerAccountId = '';
  db.gatewayIdentity.enrolledAt = null;
};

test('device token plaintext is returned once and only its hash is retained', () => {
  const devices = new Map();
  const created = createDeviceCredential({ devices, label: 'Pixel' });
  const stored = devices.get(created.device.deviceId);

  assert.match(created.token, /^awd_/);
  assert.ok(stored.secretHash);
  assert.equal(JSON.stringify(stored).includes(created.token), false);
  assert.equal(authenticateDeviceToken({ devices, token: created.token })?.deviceId, stored.deviceId);
  assert.equal(authenticateDeviceToken({ devices, token: `${created.token}bad` }), null);
});

test('an explicitly empty grant scope set never expands to owner access', () => {
  const devices = new Map();
  const created = createDeviceCredential({ devices, scopes: [] });
  assert.deepEqual(created.device.scopes, []);
  assert.deepEqual(authenticateDeviceToken({ devices, token: created.token }).scopes, []);
});

test('local recovery codes are hashed, expire, and can only be consumed once', () => {
  const localSetupCodes = new Map();
  const created = createLocalRecoveryCode({
    localSetupCodes,
    gatewayUrl: 'https://gateway.test',
    now: 1000,
    ttlMs: 5000
  });
  const stored = Array.from(localSetupCodes.values())[0];

  assert.equal(JSON.stringify(stored).includes(created.code), false);
  assert.ok(consumeLocalRecoveryCode({ localSetupCodes, code: created.code, now: 2000 }));
  assert.equal(consumeLocalRecoveryCode({ localSetupCodes, code: created.code, now: 2000 }), null);

  const expired = createLocalRecoveryCode({ localSetupCodes, gatewayUrl: 'https://gateway.test', now: 1000, ttlMs: 5 });
  assert.equal(consumeLocalRecoveryCode({ localSetupCodes, code: expired.code, now: 2000 }), null);
});

test('EdDSA pairing grants enforce issuer, audience, owner, lifetime, and signature', async () => {
  const { publicKey, privateKey } = crypto.generateKeyPairSync('ed25519');
  const publicJwk = publicKey.export({ format: 'jwk' });
  const issuer = 'https://cloud.awwal.test';
  const gatewayId = crypto.randomUUID();
  const ownerId = crypto.randomUUID();
  const now = 1_800_000_000;

  const sign = (overrides = {}) => {
    const header = Buffer.from(JSON.stringify({ alg: 'EdDSA', kid: 'test-key', typ: 'awwal-pairing+jwt' })).toString('base64url');
    const payload = Buffer.from(JSON.stringify({
      iss: issuer,
      aud: gatewayId,
      sub: ownerId,
      jti: crypto.randomUUID(),
      deviceId: crypto.randomUUID(),
      iat: now,
      exp: now + 60,
      scopes: ['gateway:read'],
      ...overrides
    })).toString('base64url');
    const signed = `${header}.${payload}`;
    return `${signed}.${crypto.sign(null, Buffer.from(signed), privateKey).toString('base64url')}`;
  };

  const verify = createPairingGrantVerifier({
    issuer,
    gatewayId,
    ownerAccountId: ownerId,
    jwksUrl: `${issuer}/.well-known/jwks.json`,
    fetchImpl: async () => ({
      ok: true,
      json: async () => ({ keys: [{ ...publicJwk, kid: 'test-key', alg: 'EdDSA', use: 'sig' }] })
    })
  });

  const claims = await verify(sign(), { now: now * 1000 });
  assert.equal(claims.sub, ownerId);
  await assert.rejects(() => verify(sign({ aud: crypto.randomUUID() }), { now: now * 1000 }), /different gateway/);
  await assert.rejects(() => verify(sign({ sub: crypto.randomUUID() }), { now: now * 1000 }), /owner/);
  await assert.rejects(() => verify(sign({ exp: now + 61 }), { now: now * 1000 }), /lifetime/);
  await assert.rejects(() => verify(sign({ iat: now + 10, exp: now + 60 }), { now: now * 1000 }), /lifetime/);
});

test('pairing grant verifier refetches JWKS once when Awwal Cloud rotates its signing key', async () => {
  const issuer = 'https://cloud.awwal.test';
  const gatewayId = crypto.randomUUID();
  const ownerId = crypto.randomUUID();
  const oldKey = crypto.generateKeyPairSync('ed25519');
  const newKey = crypto.generateKeyPairSync('ed25519');
  const jwk = (pair, kid) => ({ ...pair.publicKey.export({ format: 'jwk' }), kid, alg: 'EdDSA', use: 'sig' });
  const nowSeconds = Math.floor(Date.now() / 1000);
  const sign = (pair, kid) => {
    const header = Buffer.from(JSON.stringify({ alg: 'EdDSA', kid, typ: 'awwal-pairing+jwt' })).toString('base64url');
    const payload = Buffer.from(JSON.stringify({
      iss: issuer,
      aud: gatewayId,
      sub: ownerId,
      jti: crypto.randomUUID(),
      deviceId: crypto.randomUUID(),
      iat: nowSeconds,
      exp: nowSeconds + 60
    })).toString('base64url');
    const signed = `${header}.${payload}`;
    return `${signed}.${crypto.sign(null, Buffer.from(signed), pair.privateKey).toString('base64url')}`;
  };
  let published = [jwk(oldKey, 'cloud-1')];
  let fetches = 0;
  const verify = createPairingGrantVerifier({
    issuer,
    gatewayId,
    ownerAccountId: ownerId,
    jwksUrl: `${issuer}/.well-known/jwks.json`,
    unknownKidRefreshMs: 0,
    fetchImpl: async () => {
      fetches += 1;
      return { ok: true, json: async () => ({ keys: published }) };
    }
  });

  assert.equal((await verify(sign(oldKey, 'cloud-1'))).sub, ownerId);
  assert.equal(fetches, 1);
  published = [jwk(newKey, 'cloud-2'), jwk(oldKey, 'cloud-1')];
  assert.equal((await verify(sign(newKey, 'cloud-2'))).sub, ownerId);
  assert.equal(fetches, 2);
  await assert.rejects(() => verify(sign(crypto.generateKeyPairSync('ed25519'), 'cloud-unknown')), /unknown/);
});

test('cloud grant exchange is single use and the issued token can manage devices', async () => {
  resetDeviceState();
  const gatewayId = crypto.randomUUID();
  const ownerId = crypto.randomUUID();
  const jti = crypto.randomUUID();
  const deviceId = crypto.randomUUID();
  db.gatewayIdentity.gatewayId = gatewayId;
  db.gatewayIdentity.ownerAccountId = ownerId;

  const app = express();
  app.use(express.json());
  registerDeviceRoutes(app, {
    verifyPairingGrant: async () => ({
      jti,
      sub: ownerId,
      deviceId,
      exp: Math.floor(Date.now() / 1000) + 60,
      scopes: ['gateway:read', 'owner:manage']
    })
  });
  const server = app.listen(0);
  const port = server.address().port;
  try {
    const first = await fetch(`http://127.0.0.1:${port}/api/setup/exchange`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ grant: 'signed-test-grant', label: 'Pixel' })
    });
    assert.equal(first.status, 201);
    const bundle = await first.json();
    assert.equal(bundle.gatewayId, gatewayId);
    assert.match(bundle.deviceToken, /^awd_/);
    assert.equal(Object.hasOwn(bundle, 'gatewayApiKey'), false);

    const replay = await fetch(`http://127.0.0.1:${port}/api/setup/exchange`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ grant: 'signed-test-grant' })
    });
    assert.equal(replay.status, 409);

    const listed = await fetch(`http://127.0.0.1:${port}/api/devices`, {
      headers: { Authorization: `Bearer ${bundle.deviceToken}` }
    });
    assert.equal(listed.status, 200);
    const devices = await listed.json();
    assert.equal(devices.devices.length, 1);
    assert.equal(JSON.stringify(devices).includes('secretHash'), false);
  } finally {
    server.close();
    resetDeviceState();
  }
});

test('invalid device input leaves a recovery code usable for a corrected request', async () => {
  resetDeviceState();
  const created = createLocalRecoveryCode({ localSetupCodes: db.localSetupCodes, gatewayUrl: 'https://gateway.test' });
  const app = express();
  app.use(express.json());
  registerDeviceRoutes(app);
  const server = app.listen(0);
  const baseUrl = `http://127.0.0.1:${server.address().port}`;
  const exchange = (deviceId) => fetch(`${baseUrl}/api/setup/local-exchange`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ code: created.code, deviceId })
  });
  try {
    assert.equal((await exchange('invalid')).status, 400);
    assert.equal(db.localSetupCodes.size, 1);
    assert.equal((await exchange(crypto.randomUUID())).status, 201);
    assert.equal(db.localSetupCodes.size, 0);
  } finally {
    server.close();
    resetDeviceState();
  }
});

test('the Hermes rewind route requires the agents:execute device scope', async () => {
  resetDeviceState();
  const app = express();
  app.use(express.json());
  registerAgentRoutes(app);
  const { token } = createDeviceCredential({ devices: db.devices, scopes: ['gateway:read', 'agents:read', 'chat:write'] });
  const server = app.listen(0);
  try {
    const response = await fetch(`http://127.0.0.1:${server.address().port}/api/agents/hermes/sessions/stored-1/rewind`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ turns: 1, expectedLastUserMessageId: 'hermes_abc', clientRequestId: 'rw_0123456789' })
    });
    assert.equal(response.status, 403);
    assert.match((await response.json()).error, /agents:execute/);
  } finally {
    server.close();
    resetDeviceState();
  }
});
