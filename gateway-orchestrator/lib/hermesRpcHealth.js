import { HermesRpcClient } from '../adapters/hermesRpcClient.js';

let cached = { key: '', checkedAt: 0, ready: false };
// Concurrent probes (readiness checks, discover, heartbeat) share one WebSocket handshake.
const inFlight = new Map();

export async function probeHermesRpcReady(bridge, { timeoutMs = 5_000, force = false } = {}) {
  if (!bridge?.enabled) return true;
  const rpcUrl = String(bridge.rpcUrl || '').trim();
  const rpcToken = String(bridge.rpcToken || '').trim();
  if (!rpcUrl || !rpcToken) return false;
  const cacheKey = `${rpcUrl}\0${rpcToken.length}`;
  if (!force && cached.key === cacheKey && Date.now() - cached.checkedAt < 5_000) return cached.ready;
  if (inFlight.has(cacheKey)) return inFlight.get(cacheKey);

  const probe = runProbe({ rpcUrl, rpcToken, timeoutMs, cacheKey })
    .finally(() => inFlight.delete(cacheKey));
  inFlight.set(cacheKey, probe);
  return probe;
}

async function runProbe({ rpcUrl, rpcToken, timeoutMs, cacheKey }) {
  const client = new HermesRpcClient({
    url: rpcUrl,
    token: rpcToken,
    requestTimeoutMs: timeoutMs,
    reconnectMinMs: timeoutMs,
    reconnectMaxMs: timeoutMs
  });
  let ready = false;
  try {
    const catalog = await client.request('commands.catalog', {}, { timeoutMs });
    ready = Array.isArray(catalog?.pairs);
  } catch (_) {
    ready = false;
  } finally {
    client.close();
  }
  cached = { key: cacheKey, checkedAt: Date.now(), ready };
  return ready;
}
