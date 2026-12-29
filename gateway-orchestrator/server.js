import express from 'express';
import cors from 'cors';
import helmet from 'helmet';
import crypto from 'node:crypto';
import http from 'node:http';
import https from 'node:https';
import { config, validateRuntimeConfig } from './config.js';
import { loadTlsOptions } from './lib/tls.js';
import {
  requireGatewayAuth,
  requireOperatorAuth,
  requireOwnerAuth,
  requirePhoneScope
} from './middleware/requireGatewayAuth.js';
import { authRateLimiter, rateLimitPolicies, setupCodeRateLimiter } from './middleware/rateLimit.js';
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
import { probeBridgeDetail, registerHealthRoutes } from './lib/healthRoutes.js';
import { createPairingGrantVerifier } from './lib/pairingGrantVerifier.js';
import { registerDeviceRoutes } from './routes/devices.js';
import { startGatewayHeartbeat } from './lib/heartbeat.js';
import { attachmentStore } from './lib/attachmentStore.js';
import { sendJsonStatus } from './lib/httpErrors.js';
import { streamRuns } from './lib/streamRuns.js';
import { createPluginHost, getPluginHost, setPluginHost } from './lib/pluginHost.js';
import { getBridgeStatus } from './lib/bridgeStatus.js';
import { registerSystemRoutes } from './routes/system.js';
import { createWebhookDispatcher } from './lib/webhooks/dispatcher.js';
import { connectWebhookSources } from './lib/webhooks/sources.js';
import { registerWebhookRoutes } from './routes/webhooks.js';

const startedAt = Date.now();
const app = express();
app.disable('x-powered-by');
const PORT = config.port;
const REQUEST_TIMEOUT_MS = config.requestTimeoutMs;
let draining = false;

if (config.trustProxy) {
  app.set('trust proxy', 1);
}

app.use(helmet({
  contentSecurityPolicy: false,
  crossOriginEmbedderPolicy: false
}));
// Browser clients may read these response headers (Access-Control-Expose-Headers).
const EXPOSED_RESPONSE_HEADERS = Object.freeze([
  'Retry-After',
  'RateLimit',
  'RateLimit-Policy',
  'X-Request-Id',
  'Awwal-Stream-Id',
  'Awwal-Resume-Status'
]);
app.use(cors({
  origin(origin, callback) {
    callback(null, isTrustedOrigin(origin));
  },
  exposedHeaders: [...EXPOSED_RESPONSE_HEADERS]
}));
app.use((req, res, next) => {
  const providedRequestId = String(req.get('x-request-id') || '').trim();
  req.awwalRequestId = /^[A-Za-z0-9._:-]{8,128}$/.test(providedRequestId)
    ? providedRequestId
    : crypto.randomUUID();
  res.setHeader('X-Request-Id', req.awwalRequestId);
  next();
});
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
    `[${new Date().toISOString()}] requestId=${req.awwalRequestId} ${req.method} ${req.path}${authPresent ? ' auth=present' : ''}`
  );
  next();
});

registerHealthRoutes(app, {
  config,
  getStore: () => pairingStore,
  isDraining: () => draining,
  fetchWithTimeout
});

app.get('/.well-known/assetlinks.json', (_req, res) => {
  res.setHeader('Cache-Control', 'public, max-age=300');
  res.json([{
    relation: ['delegate_permission/common.handle_all_urls'],
    target: {
      namespace: 'android_app',
      package_name: 'com.universal.messenger',
      sha256_cert_fingerprints: [config.androidAppCertSha256]
    }
  }]);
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

// Owner automation: outbound Standard Webhooks (state lives in db, loaded at startup).
const webhookDispatcher = createWebhookDispatcher({
  db,
  persist: () => persistAuthState(),
  config: config.webhooks,
  gatewayId: () => db.gatewayIdentity.gatewayId || config.gatewayId,
  recordAudit: (type, details) => recordAuditEvent(type, details)
});
registerWebhookRoutes(app, { dispatcher: webhookDispatcher, config: config.webhooks });

// Diagnostics read model + OpenAPI 3.2 document (scope gateway:read).
registerSystemRoutes(app, {
  config,
  getStore: () => pairingStore,
  isDraining: () => draining,
  startedAt,
  probes: {
    bridge: (name, bridge, options) => probeBridgeDetail(name, bridge, { fetchWithTimeout, ...options })
  },
  streamRuns,
  webhooks: webhookDispatcher,
  getPluginHost,
  rateLimitPolicies,
  db,
  bridgeStatus: getBridgeStatus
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

app.use((req, res) => {
  res.status(404).json({
    success: false,
    error: 'Route not found.',
    code: 'ROUTE_NOT_FOUND',
    requestId: req.awwalRequestId
  });
});

app.use((error, req, res, next) => {
  if (res.headersSent) return next(error);
  const isInvalidJson = error?.type === 'entity.parse.failed';
  const isTooLarge = error?.type === 'entity.too.large';
  // body-parser marks client faults (oversized, aborted, unsupported encoding) with a 4xx status.
  const clientStatus = Number.isInteger(error?.status) && error.status >= 400 && error.status < 500
    ? error.status
    : 0;
  const status = isInvalidJson ? 400 : clientStatus || 500;
  console.error(
    `[Gateway] requestId=${req.awwalRequestId || 'unassigned'} request failed error=${error?.name || 'Error'} status=${status}`
  );
  let message = 'Internal gateway error.';
  let code = 'INTERNAL_ERROR';
  if (isInvalidJson) {
    message = 'Request body must contain valid JSON.';
    code = 'INVALID_JSON';
  } else if (isTooLarge) {
    message = 'Request body exceeds the gateway size limit.';
    code = 'PAYLOAD_TOO_LARGE';
  } else if (clientStatus) {
    message = 'Request could not be processed.';
    code = 'REQUEST_INVALID';
  }
  return sendJsonStatus(res, status, {
    success: false,
    error: message,
    code,
    requestId: req.awwalRequestId
  });
});

const startGateway = async () => {
  validateRuntimeConfig();
  // An enabled plugin that fails setup aborts startup: a silently missing policy is unsafe.
  const pluginHost = setPluginHost(createPluginHost({
    names: config.plugins.enabled,
    gatewayVersion: config.gatewayVersion,
    environment: config.nodeEnv
  }));
  await pluginHost.start();
  await loadPersistentStore();
  const disconnectWebhookSources = config.webhooks.enabled ? connectWebhookSources(webhookDispatcher) : () => {};
  if (config.webhooks.enabled) webhookDispatcher.start();
  seedDevAgents();
  seedBridgeAgents();
  const heartbeat = startGatewayHeartbeat({
    config,
    isPaired: () => Array.from(db.devices.values()).some((device) => !device.revokedAt)
  });
  const attachmentCleanup = setInterval(() => {
    attachmentStore.deleteExpired(config.attachmentUpload.ttlMs).catch((error) => {
      console.warn(`[attachments] Cleanup failed: ${error?.name || 'Error'}`);
    });
  }, Math.max(Math.min(config.attachmentUpload.ttlMs, 60 * 60 * 1000), 60_000));
  attachmentCleanup.unref?.();

  const tlsOptions = loadTlsOptions();
  const scheme = tlsOptions ? 'https' : 'http';
  const onReady = () => {
    console.log(`====================================================`);
    console.log(`Gateway Orchestrator running on: ${scheme}://localhost:${PORT}`);
    console.log(`Environment: ${config.nodeEnv}`);
    console.log(`Store: ${pairingStore?.kind || 'uninitialized'}`);
    console.log(`Mock agents: ${config.enableMockAgents ? 'enabled' : 'disabled'}`);
    console.log(`Agent bridges: ${mountedBridges.map((item) => item.type).join(', ') || 'none'}`);
    console.log(`Gateway plugins: ${pluginHost.names.join(', ') || 'none'}`);
    console.log(`Gateway auth: ${config.gatewayApiKey ? 'required' : 'open (dev)'}`);
    console.log(`Agent Registry Endpoint: ${scheme}://localhost:${PORT}/api/agents`);
    console.log(`SSE Stream Endpoint: ${scheme}://localhost:${PORT}/api/chat/stream`);
    console.log(`Action Endpoint: ${scheme}://localhost:${PORT}/api/chat/action`);
    console.log(`====================================================`);
  };

  // The agent stream contract carries the prompt in the URL. Node's 16 KiB default rejects a
  // 12,000-character prompt once it is percent-encoded (up to 9 bytes per character).
  const serverOptions = { ...tlsOptions, maxHeaderSize: 128 * 1024 };
  const server = tlsOptions ? https.createServer(serverOptions, app) : http.createServer(serverOptions, app);
  server.requestTimeout = config.inboundRequestTimeoutMs;
  server.listen(PORT, '0.0.0.0', onReady);

  let shutdownStarted = false;
  const shutdown = async (signal) => {
    if (shutdownStarted) return;
    shutdownStarted = true;
    draining = true;
    console.log(`[Gateway] ${signal} received; draining connections.`);
    heartbeat?.stop();
    clearInterval(attachmentCleanup);

    const forceClose = setTimeout(() => {
      console.warn('[Gateway] Graceful shutdown timed out; closing remaining connections.');
      server.closeAllConnections?.();
    }, 10_000);
    forceClose.unref?.();

    try {
      // Abort upstream agent streams and end SSE subscribers so server.close can finish.
      streamRuns.closeAll();
      const serverClosed = new Promise((resolve, reject) => {
        server.close((error) => error ? reject(error) : resolve());
        server.closeIdleConnections?.();
      });
      await Promise.allSettled(mountedBridges.map((bridge) => bridge.close?.()));
      await pluginHost.close();
      disconnectWebhookSources();
      await webhookDispatcher.stop();
      await persistAuthState();
      await pairingStore?.close?.();
      await serverClosed;
      clearTimeout(forceClose);
      console.log('[Gateway] Shutdown complete.');
      process.exitCode = 0;
    } catch (error) {
      console.error(`[Gateway] Shutdown failed error=${error?.name || 'Error'}`);
      process.exitCode = 1;
    }
  };
  process.once('SIGTERM', () => void shutdown('SIGTERM'));
  process.once('SIGINT', () => void shutdown('SIGINT'));
};

startGateway().catch((error) => {
  console.error('[Gateway] Startup failed:', error);
  process.exit(1);
});
