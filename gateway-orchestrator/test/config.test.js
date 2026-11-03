import assert from 'node:assert/strict';
import test from 'node:test';
import { config, normalizeAndroidCertFingerprint } from '../config.js';

test('normalizes Android certificate fingerprints for Digital Asset Links', () => {
  assert.equal(
    normalizeAndroidCertFingerprint(
      'acf3cd0d4e72ba432845face619cedebd2cb9f87ab65d02330cf60acca1abb4c'
    ),
    'AC:F3:CD:0D:4E:72:BA:43:28:45:FA:CE:61:9C:ED:EB:D2:CB:9F:87:AB:65:D0:23:30:CF:60:AC:CA:1A:BB:4C'
  );
  assert.equal(normalizeAndroidCertFingerprint('not-a-certificate'), '');
});

test('gateway env examples only use variables the gateway reads', async () => {
  const { readFile } = await import('node:fs/promises');
  const configSource = await readFile(new URL('../config.js', import.meta.url), 'utf8');
  const examples = [
    '../.env.production.example',
    '../.env.staging.example',
    '../../deploy/khanect/gateway.env.example'
  ];
  for (const example of examples) {
    const entries = new Map((await readFile(new URL(example, import.meta.url), 'utf8'))
      .split('\n')
      .map((line) => line.trim())
      .filter((line) => /^[A-Z][A-Z0-9_]*=/.test(line))
      .map((line) => [line.slice(0, line.indexOf('=')), line.slice(line.indexOf('=') + 1)]));
    for (const name of entries.keys()) {
      assert.ok(configSource.includes(`process.env.${name}`), `${example} sets unused ${name}`);
    }
    if (entries.get('HERMES_BRIDGE_ENABLED') === 'true') {
      assert.ok(entries.get('HERMES_RPC_URL'), `${example} enables Hermes without HERMES_RPC_URL`);
      assert.ok(entries.get('HERMES_RPC_TOKEN'), `${example} enables Hermes without HERMES_RPC_TOKEN`);
    }
  }
});

test('inbound request timeout is independent of the shorter upstream timeout', () => {
  assert.ok(config.inboundRequestTimeoutMs >= 120_000);
  assert.ok(config.inboundRequestTimeoutMs >= config.requestTimeoutMs);
});

test('webhook egress over plain http is refused in production', async () => {
  const { validateRuntimeConfig } = await import('../config.js');
  const base = {
    nodeEnv: 'production',
    gatewayApiKey: 'production-test-key',
    androidAppCertSha256: config.androidAppCertSha256,
    hermesBridge: {},
    plugins: { enabled: [] }
  };
  assert.throws(() => validateRuntimeConfig({ ...base, webhooks: { allowHttp: true } }), /AWWAL_WEBHOOK_ALLOW_HTTP/);
  assert.doesNotThrow(() => validateRuntimeConfig({ ...base, webhooks: { allowHttp: false } }));
  assert.doesNotThrow(() => validateRuntimeConfig({ ...base, nodeEnv: 'development', webhooks: { allowHttp: true } }));
  assert.equal(config.webhooks.allowPrivateNetworks, false);
  assert.ok(config.webhooks.timeoutMs >= 1000 && config.webhooks.timeoutMs <= 30_000);
});
