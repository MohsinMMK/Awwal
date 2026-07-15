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
