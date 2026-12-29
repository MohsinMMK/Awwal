import express from 'express';
import cookieParser from 'cookie-parser';
import helmet from 'helmet';
import rateLimit from 'express-rate-limit';
import { fileURLToPath } from 'node:url';
import crypto from 'node:crypto';
import { readFileSync } from 'node:fs';
import { existsSync } from 'node:fs';
import { config as defaultConfig } from './config.js';
import { createAuthService, accountAuthMiddleware } from './lib/authService.js';
import { loadPairingKeys, verifyGatewayPayload } from './lib/keys.js';
import { createMailer } from './lib/mailer.js';
import { registerAuthRoutes } from './routes/authRoutes.js';
import { registerInstallationRoutes } from './routes/installationRoutes.js';
import { createInstallationService } from './services/installationService.js';
import { createPairingService } from './services/pairingService.js';
import { renderDashboard } from './views/dashboard.js';

export const createCloudApp = ({
  config = defaultConfig,
  store,
  pairingKeys = null,
  mailer = null,
  googleClient = undefined
}) => {
  const app = express();
  app.disable('x-powered-by');
  if (config.trustProxy) app.set('trust proxy', 1);
  app.use(helmet({
    contentSecurityPolicy: {
      directives: {
        defaultSrc: ["'self'"],
        styleSrc: ["'unsafe-inline'"],
        scriptSrc: ["'unsafe-inline'"],
        connectSrc: ["'self'"],
        imgSrc: ["'self'", 'data:'],
        objectSrc: ["'none'"],
        frameAncestors: ["'none'"]
      }
    }
  }));
  app.use(cookieParser());
  app.use(express.json({
    limit: '256kb',
    verify(req, _res, buffer) {
      req.rawBody = buffer.toString('utf8');
    }
  }));
  app.use('/v1', (_req, res, next) => {
    res.setHeader('Cache-Control', 'no-store');
    next();
  });
  app.use((req, _res, next) => {
    console.log(`[${new Date().toISOString()}] ${req.method} ${req.path}`);
    next();
  });

  const apiRateLimiter = rateLimit({
    windowMs: 15 * 60 * 1000,
    max: 60,
    standardHeaders: true,
    legacyHeaders: false,
    message: { error: 'Too many requests. Try again later.' }
  });
  const keys = pairingKeys || loadPairingKeys({
    privateKeyPath: config.pairingPrivateKeyPath,
    publicJwkPath: config.pairingPublicJwkPath,
    previousJwksPath: config.pairingPreviousJwksPath,
    keyId: config.pairingKeyId,
    allowEphemeral: config.nodeEnv !== 'production'
  });
  const authService = createAuthService({
    store,
    issuer: config.publicUrl,
    secret: config.accessTokenSecret
  });
  const requireAccount = accountAuthMiddleware({ authService });
  const installerSha256 = config.installerSha256 || crypto.createHash('sha256')
    .update(readFileSync(config.installerPath))
    .digest('hex');
  const installationService = createInstallationService({
    store,
    publicUrl: config.publicUrl,
    installerSha256
  });
  const pairingService = createPairingService({
    store,
    issuer: config.publicUrl,
    privateKey: keys.privateKey,
    keyId: config.pairingKeyId
  });
  const resolvedMailer = mailer || createMailer({ smtp: config.smtp });

  registerAuthRoutes(app, {
    config,
    store,
    authService,
    mailer: resolvedMailer,
    googleClient,
    rateLimiter: apiRateLimiter
  });
  registerInstallationRoutes(app, {
    config,
    store,
    requireAccount,
    installationService,
    pairingService,
    verifyGatewayPayload,
    rateLimiter: apiRateLimiter
  });

  app.get('/healthz', (_req, res) => res.json({ status: 'ok', service: 'awwal-cloud' }));
  app.get('/readyz', async (_req, res) => {
    try {
      await store.healthCheck();
      res.json({ status: 'ready', store: store.kind });
    } catch {
      res.status(503).json({ status: 'not_ready', store: store.kind });
    }
  });
  app.get('/.well-known/jwks.json', (_req, res) => {
    res.setHeader('Cache-Control', 'public, max-age=300');
    res.json({ keys: keys.publicJwks || [keys.publicJwk] });
  });
  app.get('/.well-known/assetlinks.json', (_req, res) => {
    if (!config.androidAppCertSha256) return res.json([]);
    res.json([{
      relation: ['delegate_permission/common.handle_all_urls'],
      target: {
        namespace: 'android_app',
        package_name: 'com.universal.messenger',
        sha256_cert_fingerprints: [config.androidAppCertSha256]
      }
    }]);
  });
  app.get('/install.sh', (_req, res) => {
    res.setHeader('Cache-Control', 'no-store');
    res.type('text/x-shellscript').sendFile(config.installerPath);
  });
  app.get('/awwal-cli', (_req, res) => {
    res.setHeader('Cache-Control', 'no-store');
    res.type('text/x-shellscript').sendFile(fileURLToPath(new URL('./public/awwal-cli', import.meta.url)));
  });
  app.get('/:artifact.sigstore.json', (req, res, next) => {
    if (!['install.sh', 'awwal-cli'].includes(req.params.artifact)) return next();
    const path = fileURLToPath(new URL(`./public/${req.params.artifact}.sigstore.json`, import.meta.url));
    if (!existsSync(path)) return res.status(404).json({ error: 'Signature bundle is not published in this build.' });
    // The URL is stable while the signed artifact changes with each release.
    res.setHeader('Cache-Control', 'no-store');
    res.type('application/json').sendFile(path);
  });
  app.get('/', async (req, res) => {
    let account = null;
    let gateways = [];
    const token = req.cookies?.awwal_access;
    if (token) {
      try {
        const claims = await authService.verifyAccessToken(token);
        account = await store.getAccount(claims.sub);
        if (account) gateways = await store.listGatewaysForOwner(account.accountId);
      } catch {
        // Expired web session renders the signed-out dashboard.
      }
    }
    res.type('html').send(renderDashboard({
      account,
      gateways,
      signupMode: config.signupMode,
      emailEnabled: resolvedMailer.configured
    }));
  });

  return { app, authService, keys };
};
