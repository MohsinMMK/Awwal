import { join } from 'node:path';

const nodeEnv = process.env.NODE_ENV || 'development';
const isStagingOrProd = nodeEnv === 'staging' || nodeEnv === 'production';
const mockAgentsFlag = process.env.ENABLE_MOCK_AGENTS;

const missingGatewayKeyValues = new Set(['', 'REPLACE_WITH_GATEWAY_API_KEY', 'your-local-or-vps-key']);

export const validateRuntimeConfig = (runtimeConfig = config) => {
  const strictEnv = runtimeConfig.nodeEnv === 'staging' || runtimeConfig.nodeEnv === 'production';
  if (strictEnv && missingGatewayKeyValues.has(String(runtimeConfig.gatewayApiKey || '').trim())) {
    throw new Error('GATEWAY_API_KEY must be set in staging/production. Refusing to start with open gateway auth.');
  }
};

export const config = {
  nodeEnv,
  port: Number(process.env.PORT || 3000),
  requestTimeoutMs: Number(process.env.HERMES_REQUEST_TIMEOUT_MS || 15000),
  gatewayDataFile: process.env.AWWAL_GATEWAY_DATA_FILE || join(process.cwd(), '.awwal-gateway-store.json'),
  gatewayApiKey: String(process.env.GATEWAY_API_KEY || '').trim(),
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
    upstreamUrl: String(process.env.HERMES_UPSTREAM_URL || 'http://127.0.0.1:8642').trim(),
    upstreamKey: String(process.env.HERMES_UPSTREAM_KEY || '').trim(),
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
  publicGatewayBaseUrl: String(process.env.PUBLIC_GATEWAY_BASE_URL || '').trim().replace(/\/+$/, '')
};