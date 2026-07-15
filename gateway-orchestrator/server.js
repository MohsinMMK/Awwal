import express from 'express';
import cors from 'cors';
import helmet from 'helmet';
import https from 'node:https';
import { config, validateRuntimeConfig } from './config.js';
import { loadTlsOptions } from './lib/tls.js';
import {
  requireGatewayAuth,
  requireOperatorAuth,
  requireOwnerAuth,
  requirePhoneScope
} from './middleware/requireGatewayAuth.js';
import { authRateLimiter, setupCodeRateLimiter } from './middleware/rateLimit.js';
import { requireOperatorPageAccess } from './middleware/requireOperatorPageAccess.js';
import { isTrustedOrigin } from './middleware/requireTrustedOrigin.js';
import { mountAgentBridges } from './adapters/index.js';
import { registerMobileSetupRoutes } from './setup/mobileSetupRoutes.js';
import { renderAdminConsole } from './setup/renderAdminConsole.js';
import {
  loadPersistentStore,
  pairingStore,
  db,
  persistAuthState,
  recordAuditEvent,
  savePersistentStore
} from './lib/sharedState.js';
import { seedDevAgents, seedBridgeAgents, validateAgentManifest, upsertAgent, upsertDefaultSession } from './lib/agentRegistry.js';
import { sanitizeAgent, fetchWithTimeout } from './lib/helpers.js';
import { registerAgentRoutes } from './routes/agents.js';
import { registerChatRoutes } from './routes/chat.js';
import { registerAttachmentRoutes } from './routes/attachments.js';
import { registerVaultRoutes } from './routes/vault.js';
import { registerMockAgentRoutes } from './routes/mockAgents.js';
import { registerWebConsoleRoute } from './routes/webConsole.js';
import { registerHealthRoutes } from './lib/healthRoutes.js';
import { createPairingGrantVerifier } from './lib/pairingGrantVerifier.js';
import { registerDeviceRoutes } from './routes/devices.js';
import { startGatewayHeartbeat } from './lib/heartbeat.js';

const app = express();
app.disable('x-powered-by');
const PORT = config.port;
const REQUEST_TIMEOUT_MS = config.requestTimeoutMs;

if (config.trustProxy) {
  app.set('trust proxy', 1);
}

app.use(helmet({
  contentSecurityPolicy: false,
  crossOriginEmbedderPolicy: false
}));
app.use(cors({
  origin(origin, callback) {
    callback(null, isTrustedOrigin(origin));
  }
}));
app.use(express.json({ limit: '1mb' }));
app.use('/api/setup', (_req, res, next) => {
  res.setHeader('Cache-Control', 'no-store');
  next();
});
app.use('/api/', authRateLimiter);

// Log requests (never print bearer tokens)
app.use((req, res, next) => {
  const authPresent = Boolean(req.get('authorization'));
  console.log(
    `[${new Date().toISOString()}] ${req.method} ${req.path}${authPresent ? ' auth=present' : ''}`
  );
  next();
});

registerHealthRoutes(app, {
  config,
  getStore: () => pairingStore,
  fetchWithTimeout
});

const verifyPairingGrant = (
  config.controlPlaneIssuer &&
  config.controlPlaneJwksUrl &&
  config.gatewayId
) ? createPairingGrantVerifier({
    issuer: config.controlPlaneIssuer,
    jwksUrl: config.controlPlaneJwksUrl,
    jwksPath: config.controlPlaneJwksPath,
    gatewayId: config.gatewayId,
    ownerAccountId: config.ownerAccountId
  }) : null;

registerDeviceRoutes(app, { verifyPairingGrant });

// Operator health/audit console
app.get('/admin', requireOperatorPageAccess, (_req, res) => {
  res.setHeader('Content-Security-Policy', "default-src 'self'; connect-src 'self'; img-src 'self' data:; style-src 'unsafe-inline'; script-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'");
  res.setHeader('Referrer-Policy', 'no-referrer');
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.send(renderAdminConsole({ gatewayUrl: config.publicGatewayBaseUrl || `http://localhost:${PORT}` }));
});

// Mobile setup wizard routes (/setup, /api/setup/*)
registerMobileSetupRoutes(app, {
  config,
  db,
  requireGatewayAuth,
  requireOperatorAuth,
  requireOwnerAuth,
  requirePhoneScope,
  setupCodeRateLimiter,
  savePersistentStore,
  persistAuthState,
  recordAuditEvent,
  seedBridgeAgents,
  validateAgentManifest,
  upsertAgent,
  upsertDefaultSession,
  sanitizeAgent,
  fetchWithTimeout
});

// Core API routes (paths + response shapes frozen for Android client contract)
registerAgentRoutes(app);
registerAttachmentRoutes(app);
registerChatRoutes(app);
registerVaultRoutes(app);
registerMockAgentRoutes(app);
registerWebConsoleRoute(app);

// Agent bridges (server-side keys; Hermes / OpenClaw + future agents via factory)
const mountedBridges = mountAgentBridges(app, {
  requestTimeoutMs: REQUEST_TIMEOUT_MS,
  hermes: config.hermesBridge,
  openclaw: config.openclawBridge
});

const startGateway = async () => {
  validateRuntimeConfig();
  await loadPersistentStore();
  seedDevAgents();
  seedBridgeAgents();
  startGatewayHeartbeat({
    config,
    isPaired: () => Array.from(db.devices.values()).some((device) => !device.revokedAt)
  });

  const tlsOptions = loadTlsOptions();
  const scheme = tlsOptions ? 'https' : 'http';
  const onReady = () => {
    console.log(`====================================================`);
    console.log(`Gateway Orchestrator running on: ${scheme}://localhost:${PORT}`);
    console.log(`Environment: ${config.nodeEnv}`);
    console.log(`Store: ${pairingStore?.kind || 'uninitialized'}`);
    console.log(`Mock agents: ${config.enableMockAgents ? 'enabled' : 'disabled'}`);
    console.log(`Agent bridges: ${mountedBridges.map((item) => item.type).join(', ') || 'none'}`);
    console.log(`Gateway auth: ${config.gatewayApiKey ? 'required' : 'open (dev)'}`);
    console.log(`Agent Registry Endpoint: ${scheme}://localhost:${PORT}/api/agents`);
    console.log(`SSE Stream Endpoint: ${scheme}://localhost:${PORT}/api/chat/stream`);
    console.log(`Action Endpoint: ${scheme}://localhost:${PORT}/api/chat/action`);
    console.log(`====================================================`);
  };

  if (tlsOptions) {
    https.createServer(tlsOptions, app).listen(PORT, '0.0.0.0', onReady);
  } else {
    // Bind all interfaces so Android emulators can reach the host via 10.0.2.2.
    app.listen(PORT, '0.0.0.0', onReady);
  }
};

startGateway().catch((error) => {
  console.error('[Gateway] Startup failed:', error);
  process.exit(1);
});
