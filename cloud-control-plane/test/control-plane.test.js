import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import test from 'node:test';
import { fileURLToPath } from 'node:url';
import { jwtVerify } from 'jose';
import { createCloudApp } from '../app.js';
import { signGatewayPayload } from '../lib/keys.js';
import { createMemoryStore } from '../store/memoryStore.js';

const baseConfig = {
  nodeEnv: 'test',
  port: 0,
  publicUrl: 'https://cloud.awwal.test',
  trustProxy: false,
  signupMode: 'open',
  accessTokenSecret: 'test-access-secret-that-is-long-enough-for-hmac',
  pairingKeyId: 'test-pairing-key',
  pairingPrivateKeyPath: '',
  pairingPublicJwkPath: '',
  installerPath: fileURLToPath(new URL('../public/install.sh', import.meta.url)),
  androidAppCertSha256: '',
  google: { androidClientId: '', webClientId: '', webClientSecret: '', redirectUri: '' },
  smtp: { host: '', port: 587, secure: false, user: '', password: '', from: 'Awwal <test@example.com>' }
};

const startHarness = async () => {
  const store = createMemoryStore();
  await store.init();
  let sentLink = '';
  const mailer = {
    configured: true,
    async sendMagicLink({ link }) { sentLink = link; }
  };
  const built = createCloudApp({ config: baseConfig, store, mailer });
  const server = built.app.listen(0);
  const port = server.address().port;
  return {
    ...built,
    store,
    baseUrl: `http://127.0.0.1:${port}`,
    server,
    sentLink: () => sentLink,
    expectGateway: () => {}
  };
};

const signInWithEmail = async (harness, email = 'owner@example.com', state = '') => {
  const started = await fetch(`${harness.baseUrl}/v1/auth/email/start`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, ...(state ? { state } : {}) })
  });
  assert.equal(started.status, 202);
  const token = new URL(harness.sentLink()).searchParams.get('token');
  assert.ok(token);
  const callbackState = new URL(harness.sentLink()).searchParams.get('state') || '';
  const completed = await fetch(`${harness.baseUrl}/v1/auth/email/complete`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ token, ...(callbackState ? { state: callbackState } : {}) })
  });
  assert.equal(completed.status, 200);
  return completed.json();
};

test('signed-out dashboard renders with Google-only authentication', async () => {
  const store = createMemoryStore();
  await store.init();
  const built = createCloudApp({ config: baseConfig, store });
  const server = built.app.listen(0);
  const port = server.address().port;
  try {
    const response = await fetch(`http://127.0.0.1:${port}/`);
    assert.equal(response.status, 200);
    const html = await response.text();
    assert.match(html, /Continue with Google/);
    assert.doesNotMatch(html, /Email magic link/);
  } finally {
    server.close();
  }
});

test('app magic links require the state bound to the initiating device', async () => {
  const harness = await startHarness();
  const state = 'a'.repeat(43);
  try {
    const started = await fetch(`${harness.baseUrl}/v1/auth/email/start`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: 'owner@example.com', state })
    });
    assert.equal(started.status, 202);
    const callback = new URL(harness.sentLink());
    const token = callback.searchParams.get('token');
    assert.equal(callback.pathname, '/auth/email/complete/app');
    assert.equal(callback.searchParams.get('state'), state);

    const wrongState = await fetch(`${harness.baseUrl}/v1/auth/email/complete`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token, state: 'b'.repeat(43) })
    });
    assert.equal(wrongState.status, 400);

    const completed = await fetch(`${harness.baseUrl}/v1/auth/email/complete`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token, state })
    });
    assert.equal(completed.status, 200);
  } finally {
    harness.server.close();
  }
});

test('magic links are single-use and refresh tokens rotate', async () => {
  const harness = await startHarness();
  try {
    const session = await signInWithEmail(harness);
    const token = new URL(harness.sentLink()).searchParams.get('token');
    const replay = await fetch(`${harness.baseUrl}/v1/auth/email/complete`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token })
    });
    assert.equal(replay.status, 400);

    const refreshed = await fetch(`${harness.baseUrl}/v1/auth/refresh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: session.refreshToken })
    });
    assert.equal(refreshed.status, 200);
    const rotated = await refreshed.json();
    assert.notEqual(rotated.refreshToken, session.refreshToken);

    const staleRefresh = await fetch(`${harness.baseUrl}/v1/auth/refresh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: session.refreshToken })
    });
    assert.equal(staleRefresh.status, 401);

    const logout = await fetch(`${harness.baseUrl}/v1/auth/logout`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: rotated.refreshToken })
    });
    assert.equal(logout.status, 200);
    const refreshAfterLogout = await fetch(`${harness.baseUrl}/v1/auth/refresh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: rotated.refreshToken })
    });
    assert.equal(refreshAfterLogout.status, 401);
  } finally {
    harness.server.close();
  }
});

test('installation enrolls a signed gateway and issues an owner pairing grant', async () => {
  const harness = await startHarness();
  try {
    const session = await signInWithEmail(harness);
    const created = await fetch(`${harness.baseUrl}/v1/installations`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${session.accessToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ domain: 'agent.example.com', mode: 'bundled' })
    });
    assert.equal(created.status, 201);
    const installation = await created.json();
    assert.match(installation.command, /^sh -ceu /);
    assert.match(installation.command, /trap/);
    assert.match(installation.command, /sha256sum -c/);
    assert.match(installation.command, /sudo bash/);
    assert.equal(Object.hasOwn(installation, 'enrollmentToken'), false);
    const enrollmentToken = /awe_[A-Za-z0-9_-]+/.exec(installation.command)?.[0];
    assert.match(enrollmentToken, /^awe_/);
    const storedInstallation = harness.store.state.installations.get(installation.installationId);
    assert.equal(JSON.stringify(storedInstallation).includes(enrollmentToken), false);
    const duplicateInstallation = await fetch(`${harness.baseUrl}/v1/installations`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${session.accessToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ domain: 'second.example.com', mode: 'bundled' })
    });
    assert.equal(duplicateInstallation.status, 400);

    const gatewayKeys = crypto.generateKeyPairSync('ed25519');
    const gatewayId = crypto.randomUUID();
    harness.expectGateway(gatewayId);
    const rejectedPrivateIdentity = await fetch(`${harness.baseUrl}/v1/gateways/enroll`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${enrollmentToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        gatewayId,
        publicBaseUrl: 'https://agent.example.com',
        publicJwk: gatewayKeys.privateKey.export({ format: 'jwk' }),
        version: 'test-sha'
      })
    });
    assert.equal(rejectedPrivateIdentity.status, 400);
    const enrolled = await fetch(`${harness.baseUrl}/v1/gateways/enroll`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${enrollmentToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        gatewayId,
        publicBaseUrl: 'https://agent.example.com',
        publicJwk: gatewayKeys.publicKey.export({ format: 'jwk' }),
        version: 'test-sha'
      })
    });
    assert.equal(enrolled.status, 201);
    const enrollment = await enrolled.json();
    assert.equal(enrollment.installationId, installation.installationId);
    assert.match(enrollment.statusToken, /^aws_/);
    assert.equal(JSON.stringify(harness.store.state.installations.get(installation.installationId)).includes(enrollment.statusToken), false);

    const unverifiedStage = await fetch(`${harness.baseUrl}/v1/installations/${installation.installationId}/status`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${enrollment.statusToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ state: 'hermes_ready' })
    });
    assert.equal(unverifiedStage.status, 200);
    assert.deepEqual(await unverifiedStage.json(), {
      state: 'gateway_ready',
      errorCode: 'awaiting_signed_heartbeat'
    });
    const unsignedPaired = await fetch(`${harness.baseUrl}/v1/installations/${installation.installationId}/status`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${enrollment.statusToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ state: 'paired' })
    });
    assert.equal((await unsignedPaired.json()).state, 'gateway_ready', 'paired also needs a signed heartbeat');

    const heartbeatBody = JSON.stringify({ version: 'test-sha-2', readiness: 'hermes_ready', errorCode: '' });
    const timestamp = Date.now();
    const signature = signGatewayPayload({ privateKey: gatewayKeys.privateKey, timestamp, body: heartbeatBody });
    const heartbeat = await fetch(`${harness.baseUrl}/v1/gateways/${gatewayId}/heartbeat`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Awwal-Timestamp': String(timestamp),
        'X-Awwal-Signature': signature
      },
      body: heartbeatBody
    });
    assert.equal(heartbeat.status, 200);
    assert.equal(
      harness.store.state.installations.get(installation.installationId).state,
      'hermes_ready'
    );

    const staged = await fetch(`${harness.baseUrl}/v1/installations/${installation.installationId}/status`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${enrollment.statusToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ state: 'hermes_ready' })
    });
    assert.equal(staged.status, 200);
    assert.equal((await staged.json()).state, 'hermes_ready');

    // An unsigned post reports progress for the installation only; signed readiness stays.
    const progress = await fetch(`${harness.baseUrl}/v1/installations/${installation.installationId}/status`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${enrollment.statusToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ state: 'tls_waiting' })
    });
    assert.equal((await progress.json()).state, 'tls_waiting');
    assert.equal((await harness.store.getGateway(gatewayId)).readiness, 'hermes_ready');

    const deviceId = crypto.randomUUID();
    const paired = await fetch(`${harness.baseUrl}/v1/gateways/${gatewayId}/pairing-grants`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${session.accessToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ deviceId, deviceLabel: 'Pixel' })
    });
    assert.equal(paired.status, 201);
    const pairing = await paired.json();
    const cloudPublicKey = crypto.createPublicKey({ key: harness.keys.publicJwk, format: 'jwk' });
    const verified = await jwtVerify(pairing.grant, cloudPublicKey, {
      issuer: baseConfig.publicUrl,
      audience: gatewayId,
      algorithms: ['EdDSA']
    });
    assert.equal(verified.payload.deviceId, deviceId);
    assert.equal(verified.payload.sub, session.account.accountId);
    const gateway = harness.store.state.gateways.get(gatewayId);
    assert.equal(gateway.version, 'test-sha-2');
    assert.equal(JSON.stringify(gateway).includes('deviceToken'), false);

    const unclaimed = await fetch(`${harness.baseUrl}/v1/gateways/${gatewayId}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${session.accessToken}` }
    });
    assert.equal(unclaimed.status, 200);
    const replayAfterUnclaim = await fetch(`${harness.baseUrl}/v1/gateways/enroll`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${enrollmentToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        gatewayId,
        publicBaseUrl: 'https://agent.example.com',
        publicJwk: gatewayKeys.publicKey.export({ format: 'jwk' }),
        version: 'replay'
      })
    });
    assert.equal(replayAfterUnclaim.status, 401);
    const replacementInstallation = await fetch(`${harness.baseUrl}/v1/installations`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${session.accessToken}`, 'Content-Type': 'application/json' },
      body: JSON.stringify({ domain: 'replacement.example.com', mode: 'existing' })
    });
    assert.equal(replacementInstallation.status, 201);
  } finally {
    harness.server.close();
  }
});

test('cloud outage does not participate in gateway chat traffic', async () => {
  const harness = await startHarness();
  try {
    const routes = harness.app.router.stack
      .map((layer) => layer.route?.path)
      .filter(Boolean);
    assert.equal(routes.some((route) => String(route).includes('/api/chat')), false);
    assert.equal(routes.some((route) => String(route).includes('/messages')), false);
  } finally {
    harness.server.close();
  }
});

test('the Google callback rejects a request without any state', async () => {
  const harness = await startHarness();
  try {
    const response = await fetch(`${harness.baseUrl}/auth/google/callback?code=attacker-code`);
    assert.equal(response.status, 400);
    assert.match(await response.text(), /state is invalid/);
  } finally {
    await new Promise((resolve) => harness.server.close(resolve));
  }
});
