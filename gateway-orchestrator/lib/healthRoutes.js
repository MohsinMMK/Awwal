import { probeHermesRpcReady } from './hermesRpcHealth.js';
import { sendServiceUnavailable } from './httpErrors.js';

const bridgeChecks = [
  ['hermes', 'hermesBridge'],
  ['openclaw', 'openclawBridge']
];

const probeBridge = async (name, bridge, fetchWithTimeout, hermesRpcProbe) => {
  if (!bridge?.enabled) return true;
  if (name === 'hermes') return hermesRpcProbe(bridge);
  const upstreamUrl = String(bridge.upstreamUrl || '').trim().replace(/\/+$/, '');
  if (!upstreamUrl) return false;
  try {
    const response = await fetchWithTimeout(`${upstreamUrl}/health`, { method: 'GET' });
    return response.ok;
  } catch {
    return false;
  }
};

export function registerHealthRoutes(app, {
  config,
  getStore,
  isDraining = () => false,
  fetchWithTimeout,
  hermesRpcProbe = probeHermesRpcReady
}) {
  app.get('/healthz', (_req, res) => {
    res.json({ status: 'ok', service: 'awwal-gateway' });
  });

  app.get('/readyz', async (_req, res) => {
    const checks = {
      draining: !isDraining(),
      store: false
    };

    try {
      checks.store = Boolean(await getStore()?.healthCheck?.());
    } catch (error) {
      console.warn(`[health] Store readiness failed error=${error?.name || 'Error'}`);
    }

    await Promise.all(bridgeChecks.map(async ([name, configKey]) => {
      checks[name] = await probeBridge(name, config[configKey], fetchWithTimeout, hermesRpcProbe);
    }));

    const ready = Object.values(checks).every(Boolean);
    if (!ready) {
      return sendServiceUnavailable(res, {
        body: { status: 'not_ready', checks },
        retryAfterSeconds: checks.draining ? 5 : 10
      });
    }
    return res.status(200).json({ status: 'ready', checks });
  });
}
