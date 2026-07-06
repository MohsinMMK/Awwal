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
