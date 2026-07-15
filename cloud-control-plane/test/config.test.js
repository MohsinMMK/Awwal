import assert from 'node:assert/strict';
import test from 'node:test';
import { validateRuntimeConfig } from '../config.js';

const complete = {
  nodeEnv: 'production',
  databaseUrl: 'postgresql://cloud:test@postgres/cloud',
  publicUrl: 'https://cloud.awwal.example',
  accessTokenSecret: 'a'.repeat(32),
  pairingPrivateKeyPath: '/run/keys/private.pem',
  pairingPublicJwkPath: '/run/keys/public.jwk',
  signupMode: 'invite',
  androidAppCertSha256: 'AA:BB',
  google: {
    androidClientId: 'android-client',
    webClientId: 'web-client',
    webClientSecret: 'web-secret'
  },
  smtp: { host: 'smtp.example.com', user: 'user', password: 'password' }
};

test('production Cloud refuses a partially configured identity surface', () => {
  assert.doesNotThrow(() => validateRuntimeConfig(complete));
  assert.doesNotThrow(() => validateRuntimeConfig({ ...complete, smtp: {} }));
  assert.throws(
    () => validateRuntimeConfig({ ...complete, smtp: { ...complete.smtp, password: '' } }),
    /SMTP_PASSWORD/
  );
});
