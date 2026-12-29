import { exerciseSessionLifecycle } from './fixtures/session-lifecycle.js';
import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import test from 'node:test';
import pg from 'pg';
import { createPostgresStore } from '../store/postgresStore.js';

const databaseUrl = process.env.TEST_DATABASE_URL || '';

test('Postgres preserves ownership state and cascades account deletion', {
  skip: !databaseUrl
}, async () => {
  const store = createPostgresStore(databaseUrl);
  await store.init();
  const suffix = crypto.randomUUID();
  const email = `owner-${suffix}@example.com`;
  try {
    const emailAccount = await store.upsertAccount({
      provider: 'email',
      subject: email,
      email,
      displayName: ''
    });
    const googleAccount = await store.upsertAccount({
      provider: 'google',
      subject: `google-${suffix}`,
      email,
      displayName: 'Owner'
    });
    assert.equal(googleAccount.accountId, emailAccount.accountId);

    const installationId = crypto.randomUUID();
    const gatewayId = crypto.randomUUID();
    await store.createInstallation({
      installationId,
      ownerAccountId: emailAccount.accountId,
      domain: `${suffix}.example.com`,
      mode: 'bundled',
      enrollmentTokenHash: crypto.randomBytes(32).toString('hex'),
      enrollmentExpiresAt: Date.now() + 60_000,
      state: 'created'
    });
    const activeInstallation = await store.getActiveInstallationForOwner(
      emailAccount.accountId,
      Date.now()
    );
    assert.equal(activeInstallation.installationId, installationId);
    const keys = crypto.generateKeyPairSync('ed25519');
    await store.enrollGateway({
      installationId,
      gateway: {
        gatewayId,
        ownerAccountId: emailAccount.accountId,
        domain: `${suffix}.example.com`,
        publicBaseUrl: `https://${suffix}.example.com`,
        publicJwk: keys.publicKey.export({ format: 'jwk' }),
        version: 'test'
      }
    });
    assert.equal((await store.getGatewayForOwner(gatewayId, emailAccount.accountId)).gatewayId, gatewayId);

    assert.equal(await store.deleteAccount(emailAccount.accountId), true);
    assert.equal(await store.getGateway(gatewayId), null);
  } finally {
    await store.close();
  }
});


test('Postgres logout validates the refresh secret and invalidates access', { skip: !databaseUrl }, async () => {
  await exerciseSessionLifecycle(createPostgresStore(databaseUrl));
});

test('Postgres drops expired links and sessions when new ones are created', { skip: !databaseUrl }, async () => {
  const store = createPostgresStore(databaseUrl);
  await store.init();
  const pool = new pg.Pool({ connectionString: databaseUrl });
  const expired = crypto.randomBytes(32).toString('hex');
  try {
    await store.createMagicLink({ tokenHash: expired, email: 'old@example.com', expiresAt: Date.now() - 1, createdAt: 1 });
    await store.createMagicLink({
      tokenHash: crypto.randomBytes(32).toString('hex'), email: 'new@example.com', expiresAt: Date.now() + 60_000, createdAt: Date.now()
    });
    const left = await pool.query('SELECT 1 FROM cloud_magic_links WHERE token_hash=$1', [expired]);
    assert.equal(left.rowCount, 0);
  } finally {
    await pool.end();
    await store.close();
  }
});
