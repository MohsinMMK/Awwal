import crypto from 'node:crypto';

const DEVICE_TOKEN_PREFIX = 'awd_';
const DEFAULT_SCOPES = Object.freeze([
  'gateway:read',
  'chat:write',
  'agents:read',
  'agents:execute',
  'attachments:write',
  'owner:manage'
]);

const hashSecret = (value) => crypto.createHash('sha256').update(String(value || '')).digest('hex');

const safeEqualHex = (left, right) => {
  if (!left || !right || left.length !== right.length) return false;
  return crypto.timingSafeEqual(Buffer.from(left, 'hex'), Buffer.from(right, 'hex'));
};

export const normalizeDeviceScopes = (scopes) => {
  const requested = Array.isArray(scopes) ? scopes : DEFAULT_SCOPES;
  const allowed = new Set(DEFAULT_SCOPES);
  const normalized = requested
    .map((scope) => String(scope || '').trim())
    .filter((scope) => allowed.has(scope));
  return Array.from(new Set(normalized));
};

export const publicDevice = (device) => ({
  deviceId: device.deviceId,
  label: device.label,
  accountId: device.accountId || '',
  scopes: normalizeDeviceScopes(device.scopes),
  createdAt: device.createdAt,
  lastSeenAt: device.lastSeenAt || null,
  revokedAt: device.revokedAt || null
});

export const createDeviceCredential = ({
  devices,
  deviceId = crypto.randomUUID(),
  label = 'Awwal device',
  accountId = '',
  scopes = DEFAULT_SCOPES,
  now = Date.now()
}) => {
  const secret = crypto.randomBytes(32).toString('base64url');
  const token = `${DEVICE_TOKEN_PREFIX}${deviceId}.${secret}`;
  const device = {
    deviceId,
    label: String(label || 'Awwal device').trim().slice(0, 120),
    accountId: String(accountId || '').trim(),
    secretHash: hashSecret(secret),
    scopes: normalizeDeviceScopes(scopes),
    createdAt: now,
    lastSeenAt: now,
    revokedAt: null
  };
  devices.set(deviceId, device);
  return { token, device: publicDevice(device) };
};

export const authenticateDeviceToken = ({ devices, token, now = Date.now() }) => {
  const raw = String(token || '').trim();
  if (!raw.startsWith(DEVICE_TOKEN_PREFIX)) return null;
  const separator = raw.indexOf('.', DEVICE_TOKEN_PREFIX.length);
  if (separator < 0) return null;
  const deviceId = raw.slice(DEVICE_TOKEN_PREFIX.length, separator);
  const secret = raw.slice(separator + 1);
  if (!deviceId || !secret) return null;
  const device = devices.get(deviceId);
  if (!device || device.revokedAt) return null;
  if (!safeEqualHex(device.secretHash, hashSecret(secret))) return null;
  device.lastSeenAt = now;
  return device;
};

export const createLocalRecoveryCode = ({
  localSetupCodes,
  gatewayUrl,
  label = 'Recovered Awwal device',
  ttlMs = 5 * 60 * 1000,
  now = Date.now()
}) => {
  const code = crypto.randomBytes(9).toString('base64url');
  const codeHash = hashSecret(code);
  const entry = {
    codeHash,
    gatewayUrl: String(gatewayUrl || '').replace(/\/+$/, ''),
    label: String(label || 'Recovered Awwal device').trim().slice(0, 120),
    expiresAt: now + ttlMs
  };
  localSetupCodes.set(codeHash, entry);
  return { code, expiresAt: entry.expiresAt, gatewayUrl: entry.gatewayUrl };
};

export const consumeLocalRecoveryCode = ({ localSetupCodes, code, now = Date.now() }) => {
  const codeHash = hashSecret(String(code || '').trim());
  const entry = localSetupCodes.get(codeHash);
  localSetupCodes.delete(codeHash);
  if (!entry || now > entry.expiresAt) return null;
  return entry;
};

export const pruneEphemeralAuthState = ({ usedGrants, localSetupCodes, now = Date.now() }) => {
  for (const [jti, expiresAt] of usedGrants.entries()) {
    if (!expiresAt || now > expiresAt) usedGrants.delete(jti);
  }
  for (const [codeHash, entry] of localSetupCodes.entries()) {
    if (!entry?.expiresAt || now > entry.expiresAt) localSetupCodes.delete(codeHash);
  }
};

export const deviceTokenPrefix = DEVICE_TOKEN_PREFIX;
