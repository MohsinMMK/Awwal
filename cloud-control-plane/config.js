import { join } from 'node:path';

const nodeEnv = process.env.NODE_ENV || 'development';
const publicUrl = String(process.env.AWWAL_CLOUD_PUBLIC_URL || 'http://localhost:3010').trim().replace(/\/+$/, '');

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

export const config = {
  nodeEnv,
  port: Number(process.env.PORT || 3010),
  publicUrl,
  databaseUrl: String(process.env.DATABASE_URL || '').trim(),
  trustProxy: process.env.TRUST_PROXY === 'true' || process.env.TRUST_PROXY === '1',
  signupMode: String(process.env.AWWAL_SIGNUP_MODE || 'invite').trim(),
  accessTokenSecret: String(process.env.AWWAL_ACCESS_TOKEN_SECRET || '').trim(),
  pairingPrivateKeyPath: String(process.env.AWWAL_PAIRING_PRIVATE_KEY_PATH || '').trim(),
  pairingPublicJwkPath: String(process.env.AWWAL_PAIRING_PUBLIC_JWK_PATH || '').trim(),
  pairingPreviousJwksPath: String(process.env.AWWAL_PAIRING_PREVIOUS_JWKS_PATH || '').trim(),
  pairingKeyId: String(process.env.AWWAL_PAIRING_KEY_ID || 'awwal-cloud-1').trim(),
  installerPath: String(process.env.AWWAL_INSTALLER_PATH || join(process.cwd(), 'public', 'install.sh')).trim(),
  installerSha256: String(process.env.AWWAL_INSTALLER_SHA256 || '').trim(),
  androidAppCertSha256: normalizeAndroidCertFingerprint(
    process.env.AWWAL_ANDROID_APP_CERT_SHA256
  ),
  google: {
    androidClientId: String(process.env.GOOGLE_ANDROID_CLIENT_ID || '').trim(),
    webClientId: String(process.env.GOOGLE_WEB_CLIENT_ID || '').trim(),
    webClientSecret: String(process.env.GOOGLE_WEB_CLIENT_SECRET || '').trim(),
    redirectUri: String(process.env.GOOGLE_REDIRECT_URI || `${publicUrl}/auth/google/callback`).trim()
  },
  smtp: {
    host: String(process.env.SMTP_HOST || '').trim(),
    port: Number(process.env.SMTP_PORT || 587),
    secure: process.env.SMTP_SECURE === 'true' || process.env.SMTP_SECURE === '1',
    user: String(process.env.SMTP_USER || '').trim(),
    password: String(process.env.SMTP_PASSWORD || '').trim(),
    from: String(process.env.SMTP_FROM || 'Awwal <login@awwal.khanect.com>').trim()
  }
};

export const validateRuntimeConfig = (runtime = config) => {
  if (runtime.nodeEnv !== 'production') return;
  const missing = [];
  if (!runtime.databaseUrl) missing.push('DATABASE_URL');
  if (runtime.publicUrl.startsWith('http://')) missing.push('AWWAL_CLOUD_PUBLIC_URL=https://...');
  if (runtime.accessTokenSecret.length < 32) missing.push('AWWAL_ACCESS_TOKEN_SECRET');
  if (!runtime.pairingPrivateKeyPath) missing.push('AWWAL_PAIRING_PRIVATE_KEY_PATH');
  if (!runtime.pairingPublicJwkPath) missing.push('AWWAL_PAIRING_PUBLIC_JWK_PATH');
  if (!['invite', 'open'].includes(runtime.signupMode)) missing.push('AWWAL_SIGNUP_MODE=invite|open');
  if (!runtime.google.androidClientId) missing.push('GOOGLE_ANDROID_CLIENT_ID');
  if (!runtime.google.webClientId) missing.push('GOOGLE_WEB_CLIENT_ID');
  if (!runtime.google.webClientSecret) missing.push('GOOGLE_WEB_CLIENT_SECRET');
  const smtpValues = [runtime.smtp.host, runtime.smtp.user, runtime.smtp.password];
  if (smtpValues.some(Boolean) && !runtime.smtp.host) missing.push('SMTP_HOST');
  if (smtpValues.some(Boolean) && !runtime.smtp.user) missing.push('SMTP_USER');
  if (smtpValues.some(Boolean) && !runtime.smtp.password) missing.push('SMTP_PASSWORD');
  if (!normalizeAndroidCertFingerprint(runtime.androidAppCertSha256)) {
    missing.push('AWWAL_ANDROID_APP_CERT_SHA256=<SHA-256 certificate fingerprint>');
  }
  if (missing.length > 0) {
    throw new Error(`Awwal Cloud production configuration is incomplete: ${missing.join(', ')}`);
  }
};
