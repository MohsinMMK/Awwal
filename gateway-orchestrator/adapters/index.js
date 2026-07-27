import { createHermesBridge } from './hermesBridge.js';
import { createOpenclawBridge } from './openclawBridge.js';

export function mountAgentBridges(app, bridgeConfig) {
  const mounted = [];

  if (bridgeConfig.hermes.enabled) {
    const basePath = bridgeConfig.hermes.publicBasePath || '/agents/hermes';
    const router = createHermesBridge({
      bridgeKey: bridgeConfig.hermes.bridgeKey,
      rpcUrl: bridgeConfig.hermes.rpcUrl,
      rpcToken: bridgeConfig.hermes.rpcToken,
      requestTimeoutMs: bridgeConfig.requestTimeoutMs,
      publicBasePath: basePath
    });
    app.use(basePath, router);
    mounted.push({ type: 'hermes', basePath, close: () => router.closeNativeRpc?.() });
  }

  if (bridgeConfig.openclaw.enabled) {
    const basePath = bridgeConfig.openclaw.publicBasePath || '/agents/openclaw';
    const router = createOpenclawBridge({
      bridgeKey: bridgeConfig.openclaw.bridgeKey,
      upstreamUrl: bridgeConfig.openclaw.upstreamUrl,
      upstreamKey: bridgeConfig.openclaw.upstreamKey,
      requestTimeoutMs: bridgeConfig.requestTimeoutMs,
      publicBasePath: basePath
    });
    app.use(basePath, router);
    mounted.push({ type: 'openclaw', basePath, close: () => router.close?.() });
  }

  return mounted;
}

export { createHermesBridge, createOpenclawBridge };
