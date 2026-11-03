import { probeHermesRpcHealth, probeHermesRpcReady } from './hermesRpcHealth.js';
import { sendServiceUnavailable } from './httpErrors.js';

const bridgeChecks = [
  ['hermes', 'hermesBridge'],
  ['openclaw', 'openclawBridge']
];

/**
 * Detailed bridge probe shared by /readyz and /api/system/status:
 * `{ healthy, latencyMs, checkedAt, cached, errorCode }`. A disabled bridge is `healthy: null`.
 * errorCode: null | RPC_UNAVAILABLE | RPC_TIMEOUT | UPSTREAM_UNHEALTHY | UPSTREAM_UNREACHABLE | NOT_CONFIGURED.
 */
export async function probeBridgeDetail(name, bridge, {
  fetchWithTimeout,
  hermesRpcProbe,
  hermesRpcDetailProbe = probeHermesRpcHealth,
  timeoutMs = 3_000,
  now = () => Date.now()
} = {}) {
  if (!bridge?.enabled) return { healthy: null, latencyMs: null, checkedAt: null, cached: false, errorCode: null };
  const startedAt = now();
  const timed = (fields) => ({
    latencyMs: Math.max(0, now() - startedAt),
    checkedAt: new Date(now()).toISOString(),
    cached: false,
    ...fields
  });
  if (name === 'hermes') {
    if (typeof hermesRpcProbe === 'function') {
      // Injected boolean probe (tests, /readyz callers that only need readiness).
      const ready = Boolean(await hermesRpcProbe(bridge));
      return timed({ healthy: ready, errorCode: ready ? null : 'RPC_UNAVAILABLE' });
    }
    const detail = await hermesRpcDetailProbe(bridge, { timeoutMs });
    return {
      healthy: Boolean(detail.ready),
      latencyMs: detail.latencyMs,
      checkedAt: detail.checkedAt,
      cached: Boolean(detail.cached),
      errorCode: detail.errorCode || null
    };
  }
  const upstreamUrl = String(bridge.upstreamUrl || '').trim().replace(/\/+$/, '');
  if (!upstreamUrl) return timed({ healthy: false, errorCode: 'NOT_CONFIGURED' });
  try {
    const response = await fetchWithTimeout(`${upstreamUrl}/health`, { method: 'GET', signal: AbortSignal.timeout(timeoutMs) });
    return timed({ healthy: Boolean(response.ok), errorCode: response.ok ? null : 'UPSTREAM_UNHEALTHY' });
  } catch {
    return timed({ healthy: false, errorCode: 'UPSTREAM_UNREACHABLE' });
  }
}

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
      const detail = await probeBridgeDetail(name, config[configKey], { fetchWithTimeout, hermesRpcProbe });
      checks[name] = detail.healthy ?? true;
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
