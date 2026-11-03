import crypto from 'node:crypto';
import QRCode from 'qrcode';
import { createDeviceCredential } from '../lib/deviceCredentials.js';
import { probeHermesRpcReady } from '../lib/hermesRpcHealth.js';
import { renderSetupPage } from './renderSetupPage.js';
import { sendServiceUnavailable } from '../lib/httpErrors.js';

const CODE_TTL_MS = 15 * 60 * 1000;
const hashCode = (value) => crypto.createHash('sha256').update(String(value || '')).digest('hex');

const pruneExpiredSetupCodes = (setupCodes) => {
  const now = Date.now();
  for (const [code, entry] of setupCodes.entries()) {
    if (!entry || now > entry.expiresAt) {
      setupCodes.delete(code);
    }
  }
};

export function registerMobileSetupRoutes(app, deps) {
  const {
    config,
    db,
    requireGatewayAuth,
    requireOperatorAuth = requireGatewayAuth,
    requireOwnerAuth = requireGatewayAuth,
    requirePhoneScope = () => requireGatewayAuth,
    setupCodeRateLimiter,
    savePersistentStore,
    persistAuthState,
    recordAuditEvent,
    seedBridgeAgents,
    validateAgentManifest,
    upsertAgent,
    upsertDefaultSession,
    sanitizeAgent,
    fetchWithTimeout,
    hermesRpcProbe = probeHermesRpcReady
  } = deps;

  const setupCodes = db.setupCodes || new Map();
  db.setupCodes = setupCodes;
  pruneExpiredSetupCodes(setupCodes);

  const persistSetupCodes = async () => {
    pruneExpiredSetupCodes(setupCodes);
    if (typeof persistAuthState === 'function') {
      await persistAuthState();
      return;
    }
    if (typeof savePersistentStore === 'function') {
      savePersistentStore();
    }
  };

  const publicGatewayBase = () =>
    config.publicGatewayBaseUrl || `http://localhost:${config.port}`;

  const probeHermesUpstream = async () => {
    return hermesRpcProbe(config.hermesBridge);
  };

  const hermesBridgeReady = () => {
    const bridge = config.hermesBridge;
    const rpcUrl = String(bridge.rpcUrl || '');
    const rpcToken = String(bridge.rpcToken || '');
    return Boolean(
      bridge.enabled &&
      bridge.bridgeKey &&
      rpcUrl &&
      rpcToken &&
      !rpcToken.includes('REPLACE_WITH')
    );
  };

  app.get('/setup', async (req, res, next) => {
    try {
      const gatewayUrl = publicGatewayBase();
      const setupCode = String(req.query.code || '');
      const validCode = /^[A-Za-z0-9_-]{6,128}$/.test(setupCode) ? setupCode : '';
      const qrTarget = validCode
        ? `${gatewayUrl}/setup?code=${encodeURIComponent(validCode)}`
        : gatewayUrl;
      const nonce = crypto.randomBytes(18).toString('base64');
      const initialQrDataUrl = await QRCode.toDataURL(qrTarget, { width: 220, margin: 1 });
      res.setHeader(
        'Content-Security-Policy',
        `default-src 'none'; script-src 'nonce-${nonce}'; style-src 'nonce-${nonce}'; ` +
          "img-src data:; connect-src 'self'; base-uri 'none'; frame-ancestors 'none'; form-action 'none'"
      );
      res.type('html').send(renderSetupPage({
        gatewayUrl,
        setupCode: validCode,
        nonce,
        initialQrDataUrl
      }));
    } catch (error) {
      next(error);
    }
  });

  app.get('/api/setup/discover', requirePhoneScope('gateway:read'), async (_req, res) => {
    seedBridgeAgents();
    const hermesAgent = db.agents.get('hermes') || null;
    res.json({
      gatewayUrl: publicGatewayBase(),
      hermes: {
        bridgeEnabled: config.hermesBridge.enabled,
        bridgeReady: hermesBridgeReady(),
        upstreamHealthy: await probeHermesUpstream(),
        registered: Boolean(hermesAgent),
        agent: hermesAgent ? sanitizeAgent(hermesAgent) : null,
        bridgePath: config.hermesBridge.publicBasePath || '/agents/hermes'
      },
      agents: Array.from(db.agents.values()).map(sanitizeAgent)
    });
  });

  app.get('/api/setup/mobile-bundle', requireOperatorAuth, (_req, res) => {
    res.status(410).json({
      error: 'Master-key mobile bundles are retired. Use Awwal Cloud pairing or a local recovery code.'
    });
  });

  const sendNotEnrolled = (req, res) => sendServiceUnavailable(res, {
    error: 'Gateway identity is not enrolled yet.',
    code: 'GATEWAY_NOT_ENROLLED',
    retryAfterSeconds: 60,
    requestId: req.awwalRequestId
  });

  app.post('/api/setup/codes', setupCodeRateLimiter, requireOperatorAuth, async (req, res) => {
    if (config.enableLegacyPhoneAuth === false) {
      return res.status(410).json({
        error: 'Legacy setup codes are disabled. Use /api/setup/local-codes.'
      });
    }
    const gatewayId = db.gatewayIdentity?.gatewayId || config.gatewayId;
    if (!gatewayId) {
      return sendNotEnrolled(req, res);
    }
    const code = crypto.randomBytes(12).toString('hex');
    const codeHash = hashCode(code);
    const expiresAt = Date.now() + CODE_TTL_MS;
    const gatewayUrl = publicGatewayBase();
    const httpsLink = `${gatewayUrl}/setup?code=${encodeURIComponent(code)}`;
    let qrDataUrl;
    try {
      qrDataUrl = await QRCode.toDataURL(httpsLink, { width: 220, margin: 1 });
    } catch {
      return res.status(500).json({ error: 'Unable to generate the setup QR code.' });
    }
    setupCodes.set(codeHash, {
      codeHash,
      gatewayUrl,
      label: 'Awwal setup device',
      agentId: 'hermes',
      expiresAt
    });
    try {
      await persistSetupCodes();
    } catch {
      setupCodes.delete(codeHash);
      return res.status(500).json({ error: 'Unable to persist the setup code.' });
    }
    res.status(201).json({
      code,
      expiresAt,
      deepLink: httpsLink,
      httpsLink,
      qrDataUrl,
      gatewayUrl
    });
  });

  app.get('/api/setup/codes/:code', setupCodeRateLimiter, async (req, res) => {
    pruneExpiredSetupCodes(setupCodes);
    const codeHash = hashCode(req.params.code);
    const entry = setupCodes.get(codeHash);
    if (!entry || Date.now() > entry.expiresAt) {
      setupCodes.delete(codeHash);
      await persistSetupCodes().catch(() => {});
      return res.status(404).json({ error: 'Setup code is invalid or expired.' });
    }
    const gatewayId = db.gatewayIdentity?.gatewayId || config.gatewayId;
    if (!gatewayId) return sendNotEnrolled(req, res);
    const deviceId = crypto.randomUUID();
    setupCodes.delete(codeHash);
    const created = createDeviceCredential({
      devices: db.devices,
      deviceId,
      label: entry.label,
      accountId: db.gatewayIdentity?.ownerAccountId || config.ownerAccountId
    });
    try {
      await persistSetupCodes();
    } catch {
      setupCodes.set(codeHash, entry);
      db.devices.delete(deviceId);
      return res.status(500).json({ error: 'Unable to persist the device credential.' });
    }
    if (typeof recordAuditEvent === 'function') {
      recordAuditEvent('device.paired', { deviceId, method: 'legacy_setup_code' }, req);
    }
    res.json({
      gatewayUrl: entry.gatewayUrl,
      // Awwal 1.0.x reads this compatibility field as its bearer credential. It is a
      // scoped device token, never the operator GATEWAY_API_KEY.
      gatewayApiKey: created.token,
      gatewayId,
      deviceId,
      deviceToken: created.token,
      scopes: created.device.scopes,
      agentId: entry.agentId,
      connectHermes: true
    });
  });

  app.post('/api/setup/connect-hermes', requireOwnerAuth, async (req, res) => {
    seedBridgeAgents();
    const existing = db.agents.get('hermes');
    if (existing) {
      return res.json({
        success: true,
        alreadyConnected: true,
        agent: sanitizeAgent(existing)
      });
    }

    const bridge = config.hermesBridge;
    if (!bridge.enabled || !bridge.bridgeKey) {
      return res.status(400).json({
        success: false,
        error: 'Hermes bridge is not enabled on this gateway.'
      });
    }
    if (!await hermesRpcProbe(bridge)) {
      return sendServiceUnavailable(res, {
        error: 'Native Hermes RPC is unavailable.',
        code: 'HERMES_RPC_UNAVAILABLE',
        retryAfterSeconds: 15,
        requestId: req.awwalRequestId
      });
    }

    const endpoint = `${publicGatewayBase()}${bridge.publicBasePath || '/agents/hermes'}`;
    try {
      const agent = await validateAgentManifest({
        endpoint,
        apiKey: bridge.bridgeKey,
        displayName: 'Hermes'
      });
      const stored = upsertAgent(agent);
      upsertDefaultSession(stored);
      if (typeof recordAuditEvent === 'function') {
        recordAuditEvent('agent.connected', { agentId: stored.agentId || 'hermes', source: 'setup' }, req);
      }
      res.status(201).json({ success: true, agent: stored });
    } catch (error) {
      console.warn(`[setup] Hermes connection failed error=${error?.name || 'Error'}`);
      res.status(400).json({
        success: false,
        error: 'Unable to connect Hermes on this gateway.',
        code: 'HERMES_CONNECTION_FAILED',
        requestId: req.awwalRequestId
      });
    }
  });
}
