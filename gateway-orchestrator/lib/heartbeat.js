import crypto from 'node:crypto';
import { readFileSync } from 'node:fs';
import { probeHermesRpcReady } from './hermesRpcHealth.js';

const hermesReady = async (config, hermesRpcProbe) => {
  if (!config.hermesBridge?.enabled) return true;
  return hermesRpcProbe(config.hermesBridge, { timeoutMs: 5_000 });
};

export const sendGatewayHeartbeat = async ({
  config,
  fetchImpl = globalThis.fetch,
  paired = false,
  hermesRpcProbe = probeHermesRpcReady
}) => {
  if (!config.heartbeatUrl || !config.gatewayPrivateKeyPath || !config.gatewayId) return false;
  const privateKey = crypto.createPrivateKey(readFileSync(config.gatewayPrivateKeyPath, 'utf8'));
  const timestamp = Date.now();
  const ready = await hermesReady(config, hermesRpcProbe);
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
    console.warn(`[heartbeat] Awwal Cloud update failed error=${error?.name || 'Error'}`);
  });
  const initial = setTimeout(send, 5000);
  initial.unref?.();
  const timer = setInterval(send, Math.max(config.heartbeatIntervalMs, 60_000));
  timer.unref?.();
  return {
    stop() {
      clearTimeout(initial);
      clearInterval(timer);
    }
  };
};
