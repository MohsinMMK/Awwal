import crypto from 'node:crypto';
import { SignJWT, jwtVerify } from 'jose';
import { randomOpaqueToken, sha256 } from './validation.js';

const ACCESS_TTL_SECONDS = 15 * 60;
const REFRESH_TTL_MS = 30 * 24 * 60 * 60 * 1000;

export const createAuthService = ({ store, issuer, secret }) => {
  const key = new TextEncoder().encode(secret || crypto.randomBytes(32).toString('base64url'));

  const signAccessToken = async ({ account, sessionId, lastAuthAt }) => (
    new SignJWT({
      email: account.email,
      name: account.displayName || '',
      sid: sessionId,
      auth_time: Math.floor(lastAuthAt / 1000)
    })
      .setProtectedHeader({ alg: 'HS256', typ: 'JWT' })
      .setIssuer(issuer)
      .setAudience('awwal-cloud')
      .setSubject(account.accountId)
      .setIssuedAt()
      .setExpirationTime(`${ACCESS_TTL_SECONDS}s`)
      .sign(key)
  );

  const issueSession = async ({ account, lastAuthAt = Date.now() }) => {
    const sessionId = crypto.randomUUID();
    const refreshToken = randomOpaqueToken(`awr_${sessionId}.`);
    const expiresAt = Date.now() + REFRESH_TTL_MS;
    await store.createRefreshSession({
      sessionId,
      accountId: account.accountId,
      tokenHash: sha256(refreshToken),
      expiresAt,
      lastAuthAt,
      revokedAt: null
    });
    return {
      accessToken: await signAccessToken({ account, sessionId, lastAuthAt }),
      refreshToken,
      accessExpiresIn: ACCESS_TTL_SECONDS,
      refreshExpiresAt: expiresAt,
      account
    };
  };

  const verifyAccessToken = async (token) => {
    const verified = await jwtVerify(token, key, {
      issuer,
      audience: 'awwal-cloud',
      algorithms: ['HS256']
    });
    const claims = verified.payload;
    if (!claims.sid || !claims.sub || !await store.isSessionActive({
      sessionId: claims.sid, accountId: claims.sub, now: Date.now()
    })) throw new Error('Account session has been revoked or expired.');
    return claims;
  };

  const refreshSession = async (refreshToken) => {
    const match = /^awr_([0-9a-f-]{36})\.(.+)$/i.exec(String(refreshToken || ''));
    if (!match) return null;
    const sessionId = match[1];
    const nextRefreshToken = randomOpaqueToken(`awr_${sessionId}.`);
    const expiresAt = Date.now() + REFRESH_TTL_MS;
    const session = await store.rotateRefreshSession({
      sessionId,
      currentHash: sha256(refreshToken),
      nextHash: sha256(nextRefreshToken),
      expiresAt
    });
    if (!session) return null;
    const account = await store.getAccount(session.accountId);
    if (!account) return null;
    return {
      accessToken: await signAccessToken({ account, sessionId, lastAuthAt: session.lastAuthAt }),
      refreshToken: nextRefreshToken,
      accessExpiresIn: ACCESS_TTL_SECONDS,
      refreshExpiresAt: expiresAt,
      account
    };
  };

  const revokeSession = async (refreshToken) => {
    const match = /^awr_([0-9a-f-]{36})\.(.+)$/i.exec(String(refreshToken || ''));
    if (match) await store.revokeRefreshSession(match[1], sha256(refreshToken));
  };

  return { issueSession, verifyAccessToken, refreshSession, revokeSession };
};

export const accountAuthMiddleware = ({ authService }) => async (req, res, next) => {
  const authorization = String(req.get('authorization') || '');
  const token = authorization.startsWith('Bearer ')
    ? authorization.slice(7).trim()
    : req.cookies?.awwal_access || '';
  if (!token) return res.status(401).json({ error: 'Account authentication is required.' });
  try {
    const claims = await authService.verifyAccessToken(token);
    req.account = {
      accountId: claims.sub,
      email: claims.email,
      displayName: claims.name || '',
      sessionId: claims.sid,
      lastAuthAt: Number(claims.auth_time || 0) * 1000
    };
    return next();
  } catch {
    return res.status(401).json({ error: 'Account session is invalid or expired.' });
  }
};
