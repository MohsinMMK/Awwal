import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import test from 'node:test';
import { validateRuntimeConfig } from '../config.js';

const gatewayId = crypto.randomUUID();
const ownerAccountId = crypto.randomUUID();
const complete = {
  nodeEnv: 'production',
  gatewayApiKey: 'operator-recovery-key',
  gatewayId,
  ownerAccountId,
  controlPlaneIssuer: 'https://cloud.awwal.example',
  controlPlaneJwksUrl: 'https://cloud.awwal.example/.well-known/jwks.json',
  heartbeatUrl: `https://cloud.awwal.example/v1/gateways/${gatewayId}/heartbeat`,
  gatewayPrivateKeyPath: '/run/identity/private.pem',
  androidAppCertSha256:
    'AC:F3:CD:0D:4E:72:BA:43:28:45:FA:CE:61:9C:ED:EB:D2:CB:9F:87:AB:65:D0:23:30:CF:60:AC:CA:1A:BB:4C',
  enableLegacyPhoneAuth: false
};

test('Gateway Cloud enrollment configuration is all-or-nothing and origin bound', () => {
  assert.doesNotThrow(() => validateRuntimeConfig(complete));
  assert.throws(
    () => validateRuntimeConfig({ ...complete, heartbeatUrl: '' }),
    /complete or entirely unset/
  );
  assert.throws(
    () => validateRuntimeConfig({
      ...complete,
      controlPlaneJwksUrl: 'https://attacker.example/jwks.json'
    }),
    /share one HTTPS origin/
  );
});
