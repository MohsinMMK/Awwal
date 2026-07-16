import { HermesRpcClient } from '../adapters/hermesRpcClient.js';

let cached = { key: '', checkedAt: 0, ready: false };

export async function probeHermesRpcReady(bridge, { timeoutMs = 5_000, force = false } = {}) {
  if (!bridge?.enabled) return true;
  const rpcUrl = String(bridge.rpcUrl || '').trim();
  const rpcToken = String(bridge.rpcToken || '').trim();
  if (!rpcUrl || !rpcToken) return false;
  const cacheKey = `${rpcUrl}\0${rpcToken.length}`;
  if (!force && cached.key === cacheKey && Date.now() - cached.checkedAt < 5_000) return cached.ready;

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
