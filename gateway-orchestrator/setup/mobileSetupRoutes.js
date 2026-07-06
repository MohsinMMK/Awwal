import crypto from 'node:crypto';
import { renderSetupPage } from './renderSetupPage.js';

const CODE_TTL_MS = 15 * 60 * 1000;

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
    setupCodeRateLimiter,
    savePersistentStore,
    seedBridgeAgents,
    validateAgentManifest,
    upsertAgent,
    upsertDefaultSession,
    sanitizeAgent,
    fetchWithTimeout
  } = deps;

  const setupCodes = db.setupCodes || new Map();
  db.setupCodes = setupCodes;
  pruneExpiredSetupCodes(setupCodes);

  const persistSetupCodes = () => {
    pruneExpiredSetupCodes(setupCodes);
    if (typeof savePersistentStore === 'function') {
      savePersistentStore();
    }
  };

  const publicGatewayBase = () =>
    config.publicGatewayBaseUrl || `http://localhost:${config.port}`;

  const probeHermesUpstream = async () => {
    const upstream = String(config.hermesBridge.upstreamUrl || '').replace(/\/+$/, '');
    if (!upstream) return false;
    try {
      const response = await fetchWithTimeout(`${upstream}/health`, { method: 'GET' });
      return response.ok;
    } catch {
      return false;
    }
  };

  const hermesBridgeReady = () => {
    const bridge = config.hermesBridge;
    const upstreamKey = String(bridge.upstreamKey || '');
    return Boolean(
      bridge.enabled &&
      bridge.bridgeKey &&
      upstreamKey &&
      !upstreamKey.includes('REPLACE_WITH')
    );
  };

  app.get('/setup', (req, res) => {
    res.type('html').send(renderSetupPage({
      gatewayUrl: publicGatewayBase(),
      setupCode: String(req.query.code || '')
    }));
  });

  app.get('/api/setup/discover', requireGatewayAuth, async (_req, res) => {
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

  app.get('/api/setup/mobile-bundle', requireGatewayAuth, (_req, res) => {
    const gatewayUrl = publicGatewayBase();
    res.json({
      gatewayUrl,
      gatewayApiKey: config.gatewayApiKey || '',
      agentId: 'hermes',
      deepLink: `awwal://connect?gw=${encodeURIComponent(gatewayUrl)}&key=${encodeURIComponent(config.gatewayApiKey || '')}&agent=hermes`
    });
  });

  app.post('/api/setup/codes', setupCodeRateLimiter, requireGatewayAuth, (_req, res) => {
    if (!config.gatewayApiKey) {
      return res.status(400).json({ error: 'GATEWAY_API_KEY is not configured on this server.' });
    }
    const code = crypto.randomBytes(12).toString('hex');
    const expiresAt = Date.now() + CODE_TTL_MS;
    const gatewayUrl = publicGatewayBase();
    setupCodes.set(code, {
      gatewayUrl,
      gatewayApiKey: config.gatewayApiKey,
      agentId: 'hermes',
      expiresAt
    });
    persistSetupCodes();
    const deepLink = `awwal://connect?code=${code}&gw=${encodeURIComponent(gatewayUrl)}`;
    res.status(201).json({
      code,
      expiresAt,
      deepLink,
      httpsLink: `${gatewayUrl}/setup?code=${code}`,
      gatewayUrl
    });
  });

  app.get('/api/setup/codes/:code', setupCodeRateLimiter, (req, res) => {
    pruneExpiredSetupCodes(setupCodes);
    const entry = setupCodes.get(String(req.params.code || ''));
    if (!entry || Date.now() > entry.expiresAt) {
      setupCodes.delete(String(req.params.code || ''));
      persistSetupCodes();
      return res.status(404).json({ error: 'Setup code is invalid or expired.' });
    }
    setupCodes.delete(String(req.params.code || ''));
    persistSetupCodes();
    res.json({
      gatewayUrl: entry.gatewayUrl,
      gatewayApiKey: entry.gatewayApiKey,
      agentId: entry.agentId,
      connectHermes: true
    });
  });

  app.post('/api/setup/connect-hermes', requireGatewayAuth, async (_req, res) => {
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

    const endpoint = `${publicGatewayBase()}${bridge.publicBasePath || '/agents/hermes'}`;
    try {
      const agent = await validateAgentManifest({
        endpoint,
        apiKey: bridge.bridgeKey,
        displayName: 'Hermes'
      });
      const stored = upsertAgent(agent);
      upsertDefaultSession(stored);
      res.status(201).json({ success: true, agent: stored });
    } catch (error) {
      res.status(400).json({
        success: false,
        error: error.message || 'Unable to connect Hermes on this gateway.'
      });
    }
  });
}