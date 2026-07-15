import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

const readSource = (relativePath) =>
  readFile(new URL(`../${relativePath}`, import.meta.url), 'utf8');

test('file store does not persist pairing token plaintext secrets', async () => {
  const source = await readSource('store/fileStore.js');

  assert.doesNotMatch(source, /secret:\s*token\.secret/);
  assert.match(source, /secretHash:\s*token\.secretHash/);
  assert.match(source, /secret:\s*''/);
});

test('postgres store scrubs and does not persist pairing token plaintext secrets', async () => {
  const source = await readSource('store/postgresStore.js');

  assert.match(source, /UPDATE pairing_tokens SET secret = '' WHERE secret <> ''/);
  assert.match(source, /secret:\s*''/);
  assert.match(source, /VALUES \(\$1,\$2,''/);
  assert.match(source, /secret = ''/);
  assert.doesNotMatch(source, /token\.secret\s*\|\|\s*''/);
});

test('postgres import script drops legacy pairing token plaintext secrets', async () => {
  const source = await readSource('scripts/import-pairing-store.js');

  assert.match(source, /secret:\s*''/);
  assert.doesNotMatch(source, /secret:\s*token\.secret/);
});

test('device and recovery stores persist hashes without plaintext credentials', async () => {
  const fileSource = await readSource('store/fileStore.js');
  const postgresSource = await readSource('store/postgresStore.js');

  assert.match(fileSource, /secretHash: device\.secretHash/);
  assert.match(fileSource, /codeHash: entry\.codeHash/);
  assert.doesNotMatch(fileSource, /gatewayApiKey: entry\.gatewayApiKey/);
  assert.doesNotMatch(fileSource, /deviceToken:/);
  assert.match(postgresSource, /secret_hash TEXT NOT NULL/);
  assert.match(postgresSource, /code_hash TEXT PRIMARY KEY/);
  assert.doesNotMatch(postgresSource, /device_token TEXT/);
  assert.match(postgresSource, /UPDATE setup_codes SET gateway_api_key = ''/);
});
