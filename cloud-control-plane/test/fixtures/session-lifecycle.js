import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { decodeJwt } from 'jose';
import { createAuthService } from '../../lib/authService.js';

export const exerciseSessionLifecycle = async (store) => {
  await store.init();
  const account = await store.upsertAccount({ provider: 'google', subject: `lifecycle-${crypto.randomUUID()}`, email: 'lifecycle@example.com' });
  const auth = createAuthService({ store, issuer: 'https://cloud.test', secret: 'test-only-session-lifecycle-secret' });
  try {
    const first = await auth.issueSession({ account });
    await auth.revokeSession(`awr_${decodeJwt(first.accessToken).sid}.forged-secret`);
    assert.equal((await auth.verifyAccessToken(first.accessToken)).sub, account.accountId);
    const rotated = await auth.refreshSession(first.refreshToken);
    assert.ok(rotated);
    await auth.revokeSession(first.refreshToken);
    assert.equal((await auth.verifyAccessToken(rotated.accessToken)).sub, account.accountId);
    await auth.revokeSession(rotated.refreshToken);
    await assert.rejects(auth.verifyAccessToken(rotated.accessToken), /revoked or expired/);
    assert.equal(await auth.refreshSession(rotated.refreshToken), null);
    const last = await auth.issueSession({ account });
    await store.deleteAccount(account.accountId);
    await assert.rejects(auth.verifyAccessToken(last.accessToken), /revoked or expired/);
  } finally {
    await store.close();
  }
};
