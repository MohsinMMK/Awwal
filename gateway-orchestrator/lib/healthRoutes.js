const bridgeChecks = [
  ['hermes', 'hermesBridge'],
  ['openclaw', 'openclawBridge']
];

const probeBridge = async (bridge, fetchWithTimeout) => {
  if (!bridge?.enabled) return true;
  const upstreamUrl = String(bridge.upstreamUrl || '').trim().replace(/\/+$/, '');
  if (!upstreamUrl) return false;
  try {
    const response = await fetchWithTimeout(`${upstreamUrl}/health`, { method: 'GET' });
    return response.ok;
  } catch {
    return false;
  }
};

export function registerHealthRoutes(app, { config, getStore, fetchWithTimeout }) {
  app.get('/healthz', (_req, res) => {
    res.json({ status: 'ok', service: 'awwal-gateway' });
  });

  app.get('/readyz', async (_req, res) => {
    const checks = {
      store: Boolean(getStore()?.kind)
    };

    await Promise.all(bridgeChecks.map(async ([name, configKey]) => {
      checks[name] = await probeBridge(config[configKey], fetchWithTimeout);
    }));

    const ready = Object.values(checks).every(Boolean);
    res.status(ready ? 200 : 503).json({
      status: ready ? 'ready' : 'not_ready',
      checks
    });
  });
}
