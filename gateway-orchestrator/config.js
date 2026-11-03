import { join } from 'node:path';
import { BUILTIN_PLUGINS, parsePluginList, validatePluginAllowlist } from './plugins/index.js';

const nodeEnv = process.env.NODE_ENV || 'development';
const isStagingOrProd = nodeEnv === 'staging' || nodeEnv === 'production';
const mockAgentsFlag = process.env.ENABLE_MOCK_AGENTS;

const intEnv = (input, fallback, { min = 0, max = Number.MAX_SAFE_INTEGER } = {}) => {
  const raw = String(input ?? '').trim();
  const parsed = raw === '' ? fallback : Number.parseInt(raw, 10);
  const value = Number.isFinite(parsed) ? parsed : fallback;
  return Math.min(Math.max(value, min), max);
};

const missingGatewayKeyValues = new Set(['', 'REPLACE_WITH_GATEWAY_API_KEY', 'your-local-or-vps-key']);
const defaultAndroidAppCertSha256 =
  'AC:F3:CD:0D:4E:72:BA:43:28:45:FA:CE:61:9C:ED:EB:D2:CB:9F:87:AB:65:D0:23:30:CF:60:AC:CA:1A:BB:4C';

export const normalizeAndroidCertFingerprint = (value) => {
  const input = String(value || '').trim();
  const compact = /^[0-9a-f]{64}$/i.test(input)
    ? input
    : /^(?:[0-9a-f]{2}:){31}[0-9a-f]{2}$/i.test(input)
      ? input.replaceAll(':', '')
      : '';
  return compact
    ? compact.toUpperCase().match(/.{2}/g).join(':')
    : '';
};

export const validateRuntimeConfig = (runtimeConfig = config, { pluginRegistry = BUILTIN_PLUGINS } = {}) => {
  validatePluginAllowlist(runtimeConfig.plugins?.enabled || [], pluginRegistry);
  const strictEnv = runtimeConfig.nodeEnv === 'staging' || runtimeConfig.nodeEnv === 'production';
  if (strictEnv && missingGatewayKeyValues.has(String(runtimeConfig.gatewayApiKey || '').trim())) {
    throw new Error('GATEWAY_API_KEY must be set in staging/production. Refusing to start with open gateway auth.');
  }
  if (strictEnv && !normalizeAndroidCertFingerprint(runtimeConfig.androidAppCertSha256)) {
    throw new Error('AWWAL_ANDROID_APP_CERT_SHA256 must be a SHA-256 certificate fingerprint.');
  }
  const cloudValues = [
    runtimeConfig.gatewayId,
    runtimeConfig.ownerAccountId,
    runtimeConfig.controlPlaneIssuer,
    runtimeConfig.controlPlaneJwksUrl,
    runtimeConfig.heartbeatUrl,
    runtimeConfig.gatewayPrivateKeyPath
  ];
  if (cloudValues.some(Boolean) && cloudValues.some((value) => !value)) {
    throw new Error('Awwal Cloud enrollment configuration must be complete or entirely unset.');
  }
  if (cloudValues.every(Boolean)) {
    const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
    if (!uuid.test(runtimeConfig.gatewayId) || !uuid.test(runtimeConfig.ownerAccountId)) {
      throw new Error('Awwal Gateway and owner identities must be UUIDs.');
    }
    let issuer;
    let jwks;
    let heartbeat;
    try {
      issuer = new URL(runtimeConfig.controlPlaneIssuer);
      jwks = new URL(runtimeConfig.controlPlaneJwksUrl);
      heartbeat = new URL(runtimeConfig.heartbeatUrl);
    } catch {
      throw new Error('Awwal Cloud URLs are invalid.');
    }
    if (
      issuer.protocol !== 'https:' ||
      issuer.origin !== jwks.origin ||
      issuer.origin !== heartbeat.origin ||
      !heartbeat.pathname.endsWith(`/v1/gateways/${runtimeConfig.gatewayId}/heartbeat`)
    ) {
      throw new Error('Awwal Cloud issuer, JWKS, and heartbeat URLs must share one HTTPS origin.');
    }
  }
  if (runtimeConfig.nodeEnv === 'production' && runtimeConfig.webhooks?.allowHttp) {
    throw new Error('AWWAL_WEBHOOK_ALLOW_HTTP must not be enabled in production; webhook endpoints must use HTTPS.');
  }
  if (runtimeConfig.enableLegacyPhoneAuth === false && !runtimeConfig.gatewayId) {
    throw new Error('Legacy phone authentication cannot be disabled before Gateway enrollment.');
  }
  const rpcUrl = String(runtimeConfig.hermesBridge?.rpcUrl || '').trim();
  const rpcToken = String(runtimeConfig.hermesBridge?.rpcToken || '').trim();
  if (runtimeConfig.hermesBridge?.enabled && (!rpcUrl || !rpcToken)) {
    throw new Error('Enabled Hermes bridge requires HERMES_RPC_URL and HERMES_RPC_TOKEN.');
  }
  if (Boolean(rpcUrl) !== Boolean(rpcToken)) {
    throw new Error('HERMES_RPC_URL and HERMES_RPC_TOKEN must be configured together.');
  }
  if (rpcUrl) {
    let parsed;
    try {
      parsed = new URL(rpcUrl);
    } catch (_) {
      throw new Error('HERMES_RPC_URL is invalid.');
    }
    if (!['ws:', 'wss:'].includes(parsed.protocol) || parsed.username || parsed.password) {
      throw new Error('HERMES_RPC_URL must use ws or wss without embedded credentials.');
    }
  }
};

export const config = {
  nodeEnv,
  port: Number(process.env.PORT || 3000),
  requestTimeoutMs: Number(process.env.HERMES_REQUEST_TIMEOUT_MS || 15000),
  // Node's server.requestTimeout bounds receiving the whole inbound request body, so it
  // must allow a maximum-size attachment upload over a slow mobile link.
  inboundRequestTimeoutMs: Math.max(Number(process.env.HERMES_REQUEST_TIMEOUT_MS || 15000) || 0, 120_000),
  gatewayDataFile: process.env.AWWAL_GATEWAY_DATA_FILE || join(process.cwd(), '.awwal-gateway-store.json'),
  gatewayApiKey: String(process.env.GATEWAY_API_KEY || '').trim(),
  gatewayId: String(process.env.AWWAL_GATEWAY_ID || '').trim(),
  ownerAccountId: String(process.env.AWWAL_OWNER_ACCOUNT_ID || '').trim(),
  controlPlaneIssuer: String(process.env.AWWAL_CONTROL_PLANE_ISSUER || '').trim().replace(/\/+$/, ''),
  controlPlaneJwksUrl: String(process.env.AWWAL_CONTROL_PLANE_JWKS_URL || '').trim(),
  controlPlaneJwksPath: String(process.env.AWWAL_CONTROL_PLANE_JWKS_PATH || '').trim(),
  enableLegacyPhoneAuth: process.env.AWWAL_ENABLE_LEGACY_PHONE_AUTH !== 'false',
  heartbeatUrl: String(process.env.AWWAL_HEARTBEAT_URL || '').trim(),
  heartbeatIntervalMs: Number(process.env.AWWAL_HEARTBEAT_INTERVAL_MS || 5 * 60 * 1000),
  gatewayPrivateKeyPath: String(process.env.AWWAL_GATEWAY_PRIVATE_KEY_PATH || '').trim(),
  gatewayVersion: String(process.env.AWWAL_GATEWAY_VERSION || 'unknown').trim(),
  databaseUrl: String(process.env.DATABASE_URL || '').trim(),
  trustProxy: process.env.TRUST_PROXY === '1' || process.env.TRUST_PROXY === 'true',
  tlsKeyPath: String(process.env.TLS_KEY_PATH || '').trim(),
  tlsCertPath: String(process.env.TLS_CERT_PATH || '').trim(),
  enableMockAgents: mockAgentsFlag === 'true' || (!isStagingOrProd && mockAgentsFlag !== 'false'),
  enableDevSeed: process.env.ENABLE_DEV_SEED !== 'false' && (
    mockAgentsFlag === 'true' || (!isStagingOrProd && mockAgentsFlag !== 'false')
  ),
  persistSetupCodes: !isStagingOrProd,
  allowedOrigins: String(process.env.HERMES_ALLOWED_ORIGINS || '')
    .split(',')
    .map((origin) => origin.trim())
    .filter(Boolean),
  hermesBridge: {
    enabled: process.env.HERMES_BRIDGE_ENABLED === 'true',
    bridgeKey: String(process.env.HERMES_BRIDGE_KEY || '').trim(),
    rpcUrl: String(process.env.HERMES_RPC_URL || '').trim(),
    rpcToken: String(process.env.HERMES_RPC_TOKEN || '').trim(),
    publicBasePath: String(process.env.HERMES_BRIDGE_BASE_PATH || '/agents/hermes').trim()
  },
  openclawBridge: {
    enabled: process.env.OPENCLAW_BRIDGE_ENABLED === 'true',
    bridgeKey: String(process.env.OPENCLAW_BRIDGE_KEY || '').trim(),
    upstreamUrl: String(process.env.OPENCLAW_UPSTREAM_URL || 'http://127.0.0.1:18789').trim(),
    upstreamKey: String(process.env.OPENCLAW_UPSTREAM_KEY || '').trim(),
    publicBasePath: String(process.env.OPENCLAW_BRIDGE_BASE_PATH || '/agents/openclaw').trim()
  },
  enableBridgeSeed: process.env.ENABLE_BRIDGE_SEED === 'true',
  attachmentUpload: {
    maxBytes: Number(process.env.AWWAL_ATTACHMENT_MAX_BYTES || 10 * 1024 * 1024),
    ttlMs: Number(process.env.AWWAL_ATTACHMENT_TTL_MS || 15 * 60 * 1000),
    allowedMimeTypes: String(process.env.AWWAL_ATTACHMENT_MIME_ALLOWLIST || 'image/jpeg,image/png,image/webp,application/pdf,text/plain')
      .split(',')
      .map((item) => item.trim().toLowerCase())
      .filter(Boolean)
  },
  // Built-in plugins enabled by name (static registry in plugins/index.js).
  plugins: {
    enabled: parsePluginList(process.env.AWWAL_GATEWAY_PLUGINS)
  },
  // Outbound Standard Webhooks (owner automation).
  webhooks: {
    enabled: process.env.AWWAL_WEBHOOKS_ENABLED !== 'false',
    timeoutMs: intEnv(process.env.AWWAL_WEBHOOK_TIMEOUT_MS, 15_000, { min: 1000, max: 30_000 }),
    maxEndpoints: intEnv(process.env.AWWAL_WEBHOOK_MAX_ENDPOINTS, 20, { min: 1, max: 200 }),
    maxAttempts: intEnv(process.env.AWWAL_WEBHOOK_MAX_ATTEMPTS, 8, { min: 1, max: 20 }),
    allowPrivateNetworks: process.env.AWWAL_WEBHOOK_ALLOW_PRIVATE_NETWORKS === 'true',
    allowHttp: process.env.AWWAL_WEBHOOK_ALLOW_HTTP === 'true'
  },
  // SSE stream resumption (memory-only replay buffers).
  stream: {
    retryMs: intEnv(process.env.AWWAL_STREAM_RETRY_MS, 3000, { min: 1000 }),
    replayMaxFrames: intEnv(process.env.AWWAL_STREAM_REPLAY_MAX_FRAMES, 4000, { min: 1 }),
    replayMaxBytes: intEnv(process.env.AWWAL_STREAM_REPLAY_MAX_BYTES, 1024 * 1024, { min: 1024 }),
    replayTotalBytes: intEnv(process.env.AWWAL_STREAM_REPLAY_TOTAL_BYTES, 32 * 1024 * 1024, { min: 1024 }),
    retentionMs: intEnv(process.env.AWWAL_STREAM_RETENTION_MS, 300_000, { min: 0 }),
    detachGraceMs: intEnv(process.env.AWWAL_STREAM_DETACH_GRACE_MS, 120_000, { min: 0 }),
    maxRuns: intEnv(process.env.AWWAL_STREAM_MAX_RUNS, 200, { min: 1 })
  },
  publicGatewayBaseUrl: String(process.env.PUBLIC_GATEWAY_BASE_URL || '').trim().replace(/\/+$/, ''),
  androidAppCertSha256: normalizeAndroidCertFingerprint(
    process.env.AWWAL_ANDROID_APP_CERT_SHA256 || defaultAndroidAppCertSha256
  )
};
