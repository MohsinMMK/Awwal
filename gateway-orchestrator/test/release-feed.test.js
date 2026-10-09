import assert from 'node:assert/strict';
import { generateKeyPairSync } from 'node:crypto';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawnSync } from 'node:child_process';
import test from 'node:test';

test('release feed CLI verifies signatures and refuses Android-incompatible timestamps', () => {
  const directory = mkdtempSync(join(tmpdir(), 'awwal-feed-test-'));
  const fixtureKey = () => generateKeyPairSync('ec', {
    namedCurve: 'prime256v1',
    publicKeyEncoding: { type: 'spki', format: 'pem' },
    privateKeyEncoding: { type: 'pkcs8', format: 'pem' }
  });
  const keys = fixtureKey();
  const privateKey = join(directory, 'private.pem');
  const publicKey = join(directory, 'public.pem');
  const wrongKey = join(directory, 'wrong.pem');
  const apk = join(directory, 'fixture.apk');
  const feed = join(directory, 'feed.json');
  const run = (script, args) => spawnSync(process.execPath, [fileURLToPath(new URL(`../../scripts/${script}`, import.meta.url)), ...args], { encoding: 'utf8' });
  const generate = (publishedAt, requiredAfter = 'null') => run('generate-update-feed.mjs', [
    '--apk', apk, '--output', feed, '--private-key', privateKey, '--public-key', publicKey,
    '--key-id', 'test-only', '--version-name', '1.1.7', '--version-code', '33',
    '--minimum-supported-version', '32', '--rollout-percent', '100', '--rollout-salt', 'test-only-rollout-salt',
    '--published-at', publishedAt, '--required-after', requiredAfter
  ]);
  try {
    writeFileSync(privateKey, keys.privateKey, { mode: 0o600 });
    writeFileSync(publicKey, keys.publicKey);
    writeFileSync(wrongKey, fixtureKey().publicKey);
    writeFileSync(apk, 'test-only APK bytes');
    for (const timestamp of ['2026-10-09T12:00:00Z', '2028-02-29T12:00:00.123456789+05:30']) {
      const generated = generate(timestamp);
      assert.equal(generated.status, 0, generated.stderr);
      const verified = run('verify-update-feed.mjs', [feed, publicKey]);
      assert.equal(verified.status, 0, verified.stderr);
      assert.deepEqual(JSON.parse(verified.stdout), JSON.parse(generated.stdout));
    }
    assert.notEqual(run('verify-update-feed.mjs', [feed, wrongKey]).status, 0);
    const envelope = JSON.parse(readFileSync(feed, 'utf8'));
    envelope.payload = Buffer.from('{}').toString('base64url');
    writeFileSync(feed, JSON.stringify(envelope));
    assert.notEqual(run('verify-update-feed.mjs', [feed, publicKey]).status, 0);
    for (const timestamp of ['2026-10-09', '2026-02-29T12:00:00Z', '2026-04-31T12:00:00Z', '2026-10-09T24:00:00Z']) {
      assert.notEqual(generate(timestamp).status, 0, timestamp);
      assert.notEqual(generate('2026-10-09T12:00:00Z', timestamp).status, 0, timestamp);
    }
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});
