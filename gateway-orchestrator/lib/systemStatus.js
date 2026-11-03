// GET /api/system/status read model. Every field is copied explicitly ("redaction by
// construction"): config is never spread, and URLs, keys, tokens, file paths, device labels,
// account ids and IPs never appear. Pure apart from the injected probes.

export const API_VERSION = '2026-07-15';
const PROBE_TIMEOUT_MS = 3_000;

const BRIDGES = Object.freeze([
  { id: 'hermes', type: 'hermes', configKey: 'hermesBridge', transport: 'native-rpc', defaultBasePath: '/agents/hermes' },
  { id: 'openclaw', type: 'openclaw', configKey: 'openclawBridge', transport: 'openai-compatible', defaultBasePath: '/agents/openclaw' }
]);

const AGENT_STATUSES = new Set(['connected', 'disconnected', 'reconnecting', 'removed']);

/** Resolves `fallback()` if `task` does not settle within `ms` (ref'd timer; cleared on settle). */
export const withDeadline = (task, ms, fallback) => new Promise((resolve) => {
  let done = false;
  const timer = setTimeout(() => {
    if (done) return;
    done = true;
    resolve(fallback());
  }, ms);
  Promise.resolve().then(task).then(
    (value) => { if (!done) { done = true; clearTimeout(timer); resolve(value); } },
    (error) => { if (!done) { done = true; clearTimeout(timer); resolve(fallback(error)); } }
  );
});

const probeStore = async (getStore, now, timeoutMs) => {
  const store = getStore?.() || null;
  const kind = store?.kind || 'uninitialized';
  const startedAt = now();
  const healthy = await withDeadline(async () => Boolean(await store?.healthCheck?.()), timeoutMs, () => false);
  return { kind, healthy, latencyMs: Math.max(0, now() - startedAt) };
};

const agentSource = (agent, config) => {
  const endpoint = String(agent?.endpoint || '');
  if (endpoint.includes('/api/mock-agents/')) return 'mock';
  for (const bridge of BRIDGES) {
    const bridgeConfig = config?.[bridge.configKey];
    const basePath = String(bridgeConfig?.publicBasePath || bridge.defaultBasePath);
    if (agent?.agentId === bridge.id && bridgeConfig?.enabled && endpoint.replace(/\/+$/, '').endsWith(basePath)) return 'bridge';
  }
  return 'external';
};

const capabilitiesOf = (agent) => (Array.isArray(agent?.capabilities)
  ? agent.capabilities.map((value) => String(value)).slice(0, 32)
  : []);

export async function buildSystemStatus({
  config,
  getStore,
  isDraining = () => false,
  startedAt,
  probes = {},
  streamRuns = null,
  webhooks = null,
  pluginHost = null,
  rateLimitPolicies = [],
  db,
  bridgeStatus = () => null,
  packageVersion = 'unknown',
  nodeVersion = process.version,
  now = () => Date.now(),
  probeTimeoutMs = PROBE_TIMEOUT_MS
}) {
  const checkedAtMs = now();
  const draining = Boolean(isDraining());
  const probeBridge = probes.bridge || (async () => ({ healthy: null, latencyMs: null, checkedAt: null, cached: false, errorCode: null }));

  const [store, ...bridgeDetails] = await Promise.all([
    probeStore(getStore, now, probeTimeoutMs),
    ...BRIDGES.map((bridge) => {
      const bridgeConfig = config?.[bridge.configKey] || {};
      if (!bridgeConfig.enabled) {
        return { healthy: null, latencyMs: null, checkedAt: null, cached: false, errorCode: null };
      }
      return withDeadline(
        () => probeBridge(bridge.id, bridgeConfig, { timeoutMs: probeTimeoutMs }),
        probeTimeoutMs + 250,
        () => ({
          healthy: false,
          latencyMs: probeTimeoutMs,
          checkedAt: new Date(now()).toISOString(),
          cached: false,
          errorCode: bridge.id === 'hermes' ? 'RPC_TIMEOUT' : 'UPSTREAM_UNREACHABLE'
        })
      );
    })
  ]);

  const bridges = BRIDGES.map((bridge, index) => {
    const bridgeConfig = config?.[bridge.configKey] || {};
    const detail = bridgeDetails[index] || {};
    return {
      id: bridge.id,
      type: bridge.type,
      enabled: Boolean(bridgeConfig.enabled),
      basePath: String(bridgeConfig.publicBasePath || bridge.defaultBasePath),
      transport: bridge.transport,
      healthy: bridgeConfig.enabled ? (typeof detail.healthy === 'boolean' ? detail.healthy : null) : null,
      latencyMs: Number.isFinite(detail.latencyMs) ? detail.latencyMs : null,
      checkedAt: typeof detail.checkedAt === 'string' ? detail.checkedAt : null,
      cached: Boolean(detail.cached),
      errorCode: detail.errorCode || null
    };
  });

  const agents = Array.from(db?.agents?.values?.() || []).map((agent) => {
    const source = agentSource(agent, config);
    const live = source === 'bridge' ? bridgeStatus(agent.agentId) : null;
    const status = AGENT_STATUSES.has(live) ? live : String(agent.status || 'connected');
    return {
      agentId: String(agent.agentId),
      name: String(agent.name || agent.agentId),
      type: String(agent.type || 'hermes'),
      status,
      source,
      capabilities: capabilitiesOf(agent)
    };
  });

  const streamStats = streamRuns?.stats?.() || null;
  const streams = {
    active: streamStats?.active ?? 0,
    detached: streamStats?.detached ?? 0,
    retained: streamStats?.retained ?? 0,
    bufferedBytes: streamStats?.bufferedBytes ?? 0,
    limits: {
      retryMs: streamStats?.limits?.retryMs ?? config?.stream?.retryMs ?? null,
      maxFramesPerStream: streamStats?.limits?.maxFramesPerStream ?? null,
      maxBytesPerStream: streamStats?.limits?.maxBytesPerStream ?? null,
      totalBytes: streamStats?.limits?.totalBytes ?? null,
      retentionSeconds: streamStats?.limits?.retentionSeconds ?? null,
      detachGraceSeconds: streamStats?.limits?.detachGraceSeconds ?? null
    }
  };

  const summary = webhooks?.summary?.() || null;
  const webhookStatus = {
    enabled: Boolean(summary?.enabled),
    endpoints: summary?.enabled ? summary.endpoints : 0,
    enabledEndpoints: summary?.enabled ? summary.enabledEndpoints : 0,
    pendingDeliveries: summary?.enabled ? summary.pendingDeliveries : 0,
    failedDeliveries24h: summary?.enabled ? summary.failedDeliveries24h : 0,
    lastDeliveryAt: summary?.enabled ? summary.lastDeliveryAt : null
  };

  const plugins = (pluginHost?.describe?.() || []).map((plugin) => ({
    name: plugin.name,
    version: plugin.version,
    hooks: [...plugin.hooks],
    status: plugin.status,
    stats: {
      invocations: plugin.stats.invocations,
      errors: plugin.stats.errors,
      lastErrorAt: plugin.stats.lastErrorAt
    },
    metrics: plugin.metrics ?? null
  }));

  const rateLimits = rateLimitPolicies.map((policy) => ({
    name: policy.name,
    limit: policy.limit,
    windowSeconds: policy.windowSeconds,
    partition: policy.partition
  }));

  const activeDevices = Array.from(db?.devices?.values?.() || []).filter((device) => !device.revokedAt).length;

  let status = 'ok';
  if (!store.healthy) status = 'down';
  else if (
    draining ||
    bridges.some((bridge) => bridge.enabled && bridge.healthy === false) ||
    (summary?.enabled && Number(summary.autoDisabledEndpoints) > 0)
  ) status = 'degraded';

  return {
    status,
    checkedAt: new Date(checkedAtMs).toISOString(),
    gateway: {
      gatewayId: String(db?.gatewayIdentity?.gatewayId || config?.gatewayId || ''),
      version: String(config?.gatewayVersion || 'unknown'),
      packageVersion: String(packageVersion),
      apiVersion: API_VERSION,
      nodeVersion: String(nodeVersion),
      environment: String(config?.nodeEnv || 'development'),
      startedAt: new Date(startedAt).toISOString(),
      uptimeSeconds: Math.max(0, Math.floor((checkedAtMs - startedAt) / 1000)),
      draining,
      publicBaseUrl: String(config?.publicGatewayBaseUrl || '')
    },
    store,
    bridges,
    agents,
    streams,
    webhooks: webhookStatus,
    plugins,
    rateLimits,
    devices: { active: activeDevices }
  };
}
