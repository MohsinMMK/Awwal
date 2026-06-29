import { join } from 'node:path';

const nodeEnv = process.env.NODE_ENV || 'development';
const isStagingOrProd = nodeEnv === 'staging' || nodeEnv === 'production';
const mockAgentsFlag = process.env.ENABLE_MOCK_AGENTS;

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
  allowedOrigins: String(process.env.HERMES_ALLOWED_ORIGINS || '')
    .split(',')
    .map((origin) => origin.trim())
    .filter(Boolean)
};