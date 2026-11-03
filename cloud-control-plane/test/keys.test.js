import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { mkdtemp, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';
import { loadPairingKeys } from '../lib/keys.js';

test('previous JWKS publishes only public Ed25519 verification keys', async (t) => {
  const directory = await mkdtemp(join(tmpdir(), 'awwal-cloud-keys-'));
  t.after(() => rm(directory, { recursive: true, force: true }));
  const current = crypto.generateKeyPairSync('ed25519');
  const previous = crypto.generateKeyPairSync('ed25519');
  const privateKeyPath = join(directory, 'pairing-private.pem');
  const publicJwkPath = join(directory, 'pairing-public.jwk');
  const previousJwksPath = join(directory, 'previous-jwks.json');
  await writeFile(privateKeyPath, current.privateKey.export({ format: 'pem', type: 'pkcs8' }));
  await writeFile(publicJwkPath, JSON.stringify(current.publicKey.export({ format: 'jwk' })));
  await writeFile(previousJwksPath, JSON.stringify({
    keys: [
      { ...previous.privateKey.export({ format: 'jwk' }), kid: 'awwal-cloud-0' },
      { kty: 'RSA', kid: 'not-ed25519', n: 'x', e: 'AQAB' },
      { ...previous.publicKey.export({ format: 'jwk' }) }
    ]
  }));

  const keys = loadPairingKeys({ privateKeyPath, publicJwkPath, previousJwksPath, keyId: 'awwal-cloud-1' });

  assert.deepEqual(keys.publicJwks.map((key) => key.kid), ['awwal-cloud-1', 'awwal-cloud-0']);
  assert.equal(keys.publicJwks.some((key) => 'd' in key), false);
  assert.deepEqual(keys.publicJwks[1], {
    kty: 'OKP',
    crv: 'Ed25519',
    x: previous.publicKey.export({ format: 'jwk' }).x,
    kid: 'awwal-cloud-0',
    alg: 'EdDSA',
    use: 'sig'
  });
});
