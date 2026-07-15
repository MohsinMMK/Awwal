import crypto from 'node:crypto';
import { readFileSync } from 'node:fs';

const hermesReady = async (config, fetchImpl) => {
  if (!config.hermesBridge?.enabled) return true;
  const upstream = String(config.hermesBridge.upstreamUrl || '').replace(/\/+$/, '');
  if (!upstream) return false;
  try {
    const response = await fetchImpl(`${upstream}/health`, { signal: AbortSignal.timeout(5000) });
    return response.ok;
  } catch {
    return false;
  }
};

export const sendGatewayHeartbeat = async ({
  config,
  fetchImpl = globalThis.fetch,
  paired = false
}) => {
  if (!config.heartbeatUrl || !config.gatewayPrivateKeyPath || !config.gatewayId) return false;
  const privateKey = crypto.createPrivateKey(readFileSync(config.gatewayPrivateKeyPath, 'utf8'));
  const timestamp = Date.now();
  const ready = await hermesReady(config, fetchImpl);
  const body = JSON.stringify({
    version: config.gatewayVersion,
    readiness: ready ? (paired ? 'paired' : 'hermes_ready') : 'gateway_ready',
    errorCode: ready ? '' : 'hermes_unavailable'
  });
  const signature = crypto.sign(
    null,
    Buffer.from(`${timestamp}.${body}`),
    privateKey
  ).toString('base64url');
  const response = await fetchImpl(config.heartbeatUrl, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Awwal-Timestamp': String(timestamp),
      'X-Awwal-Signature': signature
    },
    body,
    signal: AbortSignal.timeout(8000)
  });
  return response.ok;
};

export const startGatewayHeartbeat = ({
  config,
  fetchImpl = globalThis.fetch,
  isPaired = () => false
}) => {
  if (!config.heartbeatUrl || !config.gatewayPrivateKeyPath || !config.gatewayId) return null;
  const send = () => sendGatewayHeartbeat({
    config,
    fetchImpl,
    paired: Boolean(isPaired())
  }).catch((error) => {
    console.warn(`[heartbeat] Awwal Cloud update failed: ${error.message}`);
  });
  const initial = setTimeout(send, 5000);
  initial.unref?.();
  const timer = setInterval(send, Math.max(config.heartbeatIntervalMs, 60_000));
  timer.unref?.();
  return timer;
};
