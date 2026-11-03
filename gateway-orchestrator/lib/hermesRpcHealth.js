import { HermesRpcClient } from '../adapters/hermesRpcClient.js';

const CACHE_TTL_MS = 5_000;
let cached = { key: '', at: 0, detail: null };
// Concurrent probes (readiness checks, discover, heartbeat, system status) share one WebSocket handshake.
const inFlight = new Map();

/**
 * Detailed Hermes RPC probe: `{ ready, latencyMs, checkedAt, cached, errorCode }` where
 * errorCode is null | RPC_TIMEOUT | RPC_UNAVAILABLE | NOT_CONFIGURED. Results are cached for
 * 5 s and concurrent callers share one in-flight probe.
 */
export async function probeHermesRpcHealth(bridge, { timeoutMs = 5_000, force = false, now = () => Date.now() } = {}) {
  if (!bridge?.enabled) {
    return { ready: true, latencyMs: null, checkedAt: null, cached: false, errorCode: null };
  }
  const rpcUrl = String(bridge.rpcUrl || '').trim();
  const rpcToken = String(bridge.rpcToken || '').trim();
  if (!rpcUrl || !rpcToken) {
    return { ready: false, latencyMs: null, checkedAt: new Date(now()).toISOString(), cached: false, errorCode: 'NOT_CONFIGURED' };
  }
  const cacheKey = `${rpcUrl}\0${rpcToken.length}`;
  if (!force && cached.key === cacheKey && cached.detail && now() - cached.at < CACHE_TTL_MS) {
    return { ...cached.detail, cached: true };
  }
  if (inFlight.has(cacheKey)) return inFlight.get(cacheKey);

  const probe = runProbe({ rpcUrl, rpcToken, timeoutMs, cacheKey, now })
    .finally(() => inFlight.delete(cacheKey));
  inFlight.set(cacheKey, probe);
  return probe;
}

/** Boolean readiness (unchanged contract used by /readyz, discover and setup). */
export async function probeHermesRpcReady(bridge, options = {}) {
  return (await probeHermesRpcHealth(bridge, options)).ready;
}

async function runProbe({ rpcUrl, rpcToken, timeoutMs, cacheKey, now }) {
  const client = new HermesRpcClient({
    url: rpcUrl,
    token: rpcToken,
    requestTimeoutMs: timeoutMs,
    reconnectMinMs: timeoutMs,
    reconnectMaxMs: timeoutMs
  });
  const startedAt = now();
  let ready = false;
  let errorCode = null;
  try {
    const catalog = await client.request('commands.catalog', {}, { timeoutMs });
    ready = Array.isArray(catalog?.pairs);
    if (!ready) errorCode = 'RPC_UNAVAILABLE';
  } catch (error) {
    ready = false;
    errorCode = /timed out/i.test(String(error?.message || '')) ? 'RPC_TIMEOUT' : 'RPC_UNAVAILABLE';
  } finally {
    client.close();
  }
  const finishedAt = now();
  const detail = {
    ready,
    latencyMs: errorCode === 'RPC_TIMEOUT' ? timeoutMs : Math.max(0, finishedAt - startedAt),
    checkedAt: new Date(finishedAt).toISOString(),
    cached: false,
    errorCode
  };
  cached = { key: cacheKey, at: finishedAt, detail };
  return detail;
}
