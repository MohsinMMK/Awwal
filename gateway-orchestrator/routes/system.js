import { readFileSync } from 'node:fs';
import { requirePhoneScope as defaultRequirePhoneScope } from '../middleware/requireGatewayAuth.js';
import { buildSystemStatus } from '../lib/systemStatus.js';
import { buildOpenApiDocument } from '../lib/openapi.js';

const readPackageVersion = () => {
  try {
    return String(JSON.parse(readFileSync(new URL('../package.json', import.meta.url), 'utf8')).version || 'unknown');
  } catch {
    return 'unknown';
  }
};

/**
 * GET /api/system/status (diagnostic read model, always 200) and GET /api/openapi.json,
 * both scope gateway:read. `/healthz` and `/readyz` remain the orchestration probes.
 */
export function registerSystemRoutes(app, {
  config,
  getStore,
  isDraining = () => false,
  startedAt = Date.now(),
  probes,
  streamRuns,
  webhooks,
  getPluginHost = () => null,
  rateLimitPolicies = [],
  db,
  bridgeStatus,
  requirePhoneScope = defaultRequirePhoneScope,
  packageVersion = readPackageVersion()
}) {
  const requireRead = requirePhoneScope('gateway:read');
  let baseDocument = null;

  app.get('/api/system/status', requireRead, async (_req, res) => {
    const status = await buildSystemStatus({
      config,
      getStore,
      isDraining,
      startedAt,
      probes,
      streamRuns,
      webhooks,
      pluginHost: getPluginHost(),
      rateLimitPolicies,
      db,
      bridgeStatus,
      packageVersion
    });
    res.setHeader('Cache-Control', 'no-store');
    res.json(status);
  });

  app.get('/api/openapi.json', requireRead, (req, res) => {
    // Built once per process; only `servers` depends on the request when no public URL is set.
    baseDocument ||= buildOpenApiDocument({ gatewayVersion: config.gatewayVersion });
    const serverUrl = config.publicGatewayBaseUrl || `${req.protocol}://${req.get('host')}`;
    res.setHeader('Cache-Control', 'no-cache');
    res.type('application/json').send(JSON.stringify({ ...baseDocument, servers: [{ url: serverUrl }] }));
  });
}
