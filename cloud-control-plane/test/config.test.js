import assert from 'node:assert/strict';
import test from 'node:test';
import { normalizeAndroidCertFingerprint, validateRuntimeConfig } from '../config.js';

const releaseFingerprint = 'acf3cd0d4e72ba432845face619cedebd2cb9f87ab65d02330cf60acca1abb4c';

const complete = {
  nodeEnv: 'production',
  databaseUrl: 'postgresql://cloud:test@postgres/cloud',
  publicUrl: 'https://cloud.awwal.example',
  accessTokenSecret: 'a'.repeat(32),
  pairingPrivateKeyPath: '/run/keys/private.pem',
  pairingPublicJwkPath: '/run/keys/public.jwk',
  signupMode: 'invite',
  androidAppCertSha256: releaseFingerprint,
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

test('Android certificate fingerprint is emitted in Digital Asset Links format', () => {
  assert.equal(
    normalizeAndroidCertFingerprint(releaseFingerprint),
    'AC:F3:CD:0D:4E:72:BA:43:28:45:FA:CE:61:9C:ED:EB:D2:CB:9F:87:AB:65:D0:23:30:CF:60:AC:CA:1A:BB:4C'
  );
  assert.equal(normalizeAndroidCertFingerprint('AA:BB'), '');
});
