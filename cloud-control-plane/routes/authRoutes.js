import crypto from 'node:crypto';
import { OAuth2Client } from 'google-auth-library';
import { normalizeEmail, randomOpaqueToken, sha256, validEmail } from '../lib/validation.js';

const MAGIC_TTL_MS = 10 * 60 * 1000;
const EMAIL_STATE_PATTERN = /^[A-Za-z0-9_-]{43,128}$/;
const magicTokenHash = (token, state = '') => sha256(state ? `${token}.${state}` : token);

const sessionPayload = (session) => ({
  accessToken: session.accessToken,
  refreshToken: session.refreshToken,
  accessExpiresIn: session.accessExpiresIn,
  refreshExpiresAt: session.refreshExpiresAt,
  account: session.account
});

const setSessionCookies = (res, session, secure) => {
  const options = { httpOnly: true, secure, sameSite: 'lax', path: '/' };
  res.cookie('awwal_access', session.accessToken, { ...options, maxAge: session.accessExpiresIn * 1000 });
  res.cookie('awwal_refresh', session.refreshToken, { ...options, maxAge: Math.max(0, session.refreshExpiresAt - Date.now()) });
};

const clearSessionCookies = (res, secure) => {
  const options = { httpOnly: true, secure, sameSite: 'lax', path: '/' };
  res.clearCookie('awwal_access', options);
  res.clearCookie('awwal_refresh', options);
};

export function registerAuthRoutes(app, {
  config,
  store,
  authService,
  mailer,
  googleClient = new OAuth2Client(),
  rateLimiter
}) {
  const secureCookies = config.publicUrl.startsWith('https://');

  const accountAllowed = async (email) => (
    config.signupMode === 'open' || await store.isInviteAllowed(email)
  );

  const finishMagicLink = async (token, state = '') => {
    const normalizedToken = String(token || '').trim();
    const normalizedState = String(state || '').trim();
    if (!normalizedToken || (normalizedState && !EMAIL_STATE_PATTERN.test(normalizedState))) {
      throw new Error('Magic link is invalid or expired.');
    }
    const link = await store.consumeMagicLink(magicTokenHash(normalizedToken, normalizedState));
    if (!link) throw new Error('Magic link is invalid or expired.');
    if (!await accountAllowed(link.email)) throw new Error('This account is not invited to the beta.');
    const account = await store.upsertAccount({
      provider: 'email',
      subject: link.email,
      email: link.email,
      displayName: ''
    });
    return authService.issueSession({ account });
  };

  app.post('/v1/auth/google', rateLimiter, async (req, res) => {
    const idToken = String(req.body?.idToken || '');
    const nonce = String(req.body?.nonce || '');
    if (!idToken || !nonce) return res.status(400).json({ error: 'idToken and nonce are required.' });
    const audiences = [config.google.androidClientId, config.google.webClientId].filter(Boolean);
    if (audiences.length === 0) return res.status(503).json({ error: 'Google sign-in is not configured.' });
    try {
      const ticket = await googleClient.verifyIdToken({ idToken, audience: audiences });
      const payload = ticket.getPayload();
      if (!payload?.sub || !payload?.email || payload.email_verified !== true) {
        throw new Error('Google account email is not verified.');
      }
      if (!payload.nonce || payload.nonce !== nonce) throw new Error('Google sign-in nonce does not match.');
      const email = normalizeEmail(payload.email);
      if (!await accountAllowed(email)) return res.status(403).json({ error: 'This account is not invited to the beta.' });
      const account = await store.upsertAccount({
        provider: 'google',
        subject: payload.sub,
        email,
        displayName: payload.name || ''
      });
      const session = await authService.issueSession({ account });
      setSessionCookies(res, session, secureCookies);
      res.json(sessionPayload(session));
    } catch (error) {
      res.status(401).json({ error: error.message || 'Google sign-in failed.' });
    }
  });

  app.post('/v1/auth/email/start', rateLimiter, async (req, res) => {
    const email = normalizeEmail(req.body?.email);
    const state = String(req.body?.state || '').trim();
    if (!validEmail(email)) return res.status(400).json({ error: 'A valid email address is required.' });
    if (state && !EMAIL_STATE_PATTERN.test(state)) {
      return res.status(400).json({ error: 'Email sign-in state is invalid.' });
    }
    if (!mailer.configured) return res.status(503).json({ error: 'Email sign-in is not configured.' });
    const expiresAt = Date.now() + MAGIC_TTL_MS;
    if (!await accountAllowed(email)) {
      return res.status(202).json({ accepted: true, expiresAt });
    }
    const token = randomOpaqueToken('awm_');
    await store.createMagicLink({
      tokenHash: magicTokenHash(token, state),
      email,
      expiresAt,
      createdAt: Date.now()
    });
    const linkUrl = new URL(
      state ? '/auth/email/complete/app' : '/auth/email/complete',
      config.publicUrl
    );
    linkUrl.searchParams.set('token', token);
    if (state) linkUrl.searchParams.set('state', state);
    const link = linkUrl.toString();
    await mailer.sendMagicLink({ email, link });
    res.status(202).json({ accepted: true, expiresAt });
  });

  app.post('/v1/auth/email/complete', rateLimiter, async (req, res) => {
    try {
      const session = await finishMagicLink(req.body?.token, req.body?.state);
      setSessionCookies(res, session, secureCookies);
      res.json(sessionPayload(session));
    } catch (error) {
      res.status(400).json({ error: error.message || 'Magic link could not be completed.' });
    }
  });

  app.get(['/auth/email/complete', '/auth/email/complete/app'], rateLimiter, async (req, res) => {
    try {
      const session = await finishMagicLink(req.query.token, req.query.state);
      setSessionCookies(res, session, secureCookies);
      res.redirect('/');
    } catch (error) {
      res.status(400).type('html').send(`<h1>Unable to sign in</h1><p>${String(error.message || 'The link is invalid.').replace(/[<>&]/g, '')}</p>`);
    }
  });

  app.post('/v1/auth/refresh', rateLimiter, async (req, res) => {
    const refreshToken = req.body?.refreshToken || req.cookies?.awwal_refresh || '';
    const session = await authService.refreshSession(refreshToken);
    if (!session) return res.status(401).json({ error: 'Refresh session is invalid or expired.' });
    setSessionCookies(res, session, secureCookies);
    res.json(sessionPayload(session));
  });

  app.post('/v1/auth/logout', async (req, res) => {
    await authService.revokeSession(req.body?.refreshToken || req.cookies?.awwal_refresh || '');
    clearSessionCookies(res, secureCookies);
    res.json({ success: true });
  });

  app.get('/auth/google/start', rateLimiter, (req, res) => {
    if (!config.google.webClientId || !config.google.webClientSecret) {
      return res.status(503).type('text').send('Google web sign-in is not configured.');
    }
    const state = randomOpaqueToken('state_');
    const verifier = randomOpaqueToken('pkce_');
    const challenge = crypto.createHash('sha256').update(verifier).digest('base64url');
    const cookieOptions = { httpOnly: true, secure: secureCookies, sameSite: 'lax', maxAge: 10 * 60 * 1000, path: '/' };
    res.cookie('awwal_oauth_state', state, cookieOptions);
    res.cookie('awwal_pkce_verifier', verifier, cookieOptions);
    const params = new URLSearchParams({
      client_id: config.google.webClientId,
      redirect_uri: config.google.redirectUri,
      response_type: 'code',
      scope: 'openid email profile',
      state,
      code_challenge: challenge,
      code_challenge_method: 'S256',
      access_type: 'offline',
      prompt: 'select_account'
    });
    res.redirect(`https://accounts.google.com/o/oauth2/v2/auth?${params}`);
  });

  app.get('/auth/google/callback', rateLimiter, async (req, res) => {
    if (!req.query.code || !req.query.state || req.query.state !== req.cookies?.awwal_oauth_state) {
      return res.status(400).type('text').send('Google sign-in state is invalid.');
    }
    try {
      const tokenResponse = await fetch('https://oauth2.googleapis.com/token', {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: new URLSearchParams({
          client_id: config.google.webClientId,
          client_secret: config.google.webClientSecret,
          redirect_uri: config.google.redirectUri,
          code: String(req.query.code),
          code_verifier: req.cookies?.awwal_pkce_verifier || '',
          grant_type: 'authorization_code'
        })
      });
      if (!tokenResponse.ok) throw new Error('Google token exchange failed.');
      const tokens = await tokenResponse.json();
      const ticket = await googleClient.verifyIdToken({ idToken: tokens.id_token, audience: config.google.webClientId });
      const payload = ticket.getPayload();
      const email = normalizeEmail(payload?.email);
      if (!payload?.sub || !validEmail(email) || payload.email_verified !== true) throw new Error('Google account is invalid.');
      if (!await accountAllowed(email)) throw new Error('This account is not invited to the beta.');
      const account = await store.upsertAccount({ provider: 'google', subject: payload.sub, email, displayName: payload.name || '' });
      const session = await authService.issueSession({ account });
      setSessionCookies(res, session, secureCookies);
      res.clearCookie('awwal_oauth_state');
      res.clearCookie('awwal_pkce_verifier');
      res.redirect('/');
    } catch (error) {
      res.status(401).type('text').send(error.message || 'Google sign-in failed.');
    }
  });
}
