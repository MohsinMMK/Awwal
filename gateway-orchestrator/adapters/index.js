import { createHermesBridge } from './hermesBridge.js';
import { createOpenclawBridge } from './openclawBridge.js';

export function mountAgentBridges(app, bridgeConfig) {
  const mounted = [];

  if (bridgeConfig.hermes.enabled) {
    const basePath = bridgeConfig.hermes.publicBasePath || '/agents/hermes';
    app.use(
      basePath,
      createHermesBridge({
        bridgeKey: bridgeConfig.hermes.bridgeKey,
        upstreamUrl: bridgeConfig.hermes.upstreamUrl,
        upstreamKey: bridgeConfig.hermes.upstreamKey,
        requestTimeoutMs: bridgeConfig.requestTimeoutMs,
        publicBasePath: basePath
      })
    );
    mounted.push({ type: 'hermes', basePath });
  }

  if (bridgeConfig.openclaw.enabled) {
    const basePath = bridgeConfig.openclaw.publicBasePath || '/agents/openclaw';
    app.use(
      basePath,
      createOpenclawBridge({
        bridgeKey: bridgeConfig.openclaw.bridgeKey,
        upstreamUrl: bridgeConfig.openclaw.upstreamUrl,
        upstreamKey: bridgeConfig.openclaw.upstreamKey,
        requestTimeoutMs: bridgeConfig.requestTimeoutMs,
        publicBasePath: basePath
      })
    );
    mounted.push({ type: 'openclaw', basePath });
  }

  return mounted;
}

export { createHermesBridge, createOpenclawBridge };