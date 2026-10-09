import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';

test('a rejected persistence write does not poison later queued writes', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'awwal-persist-recovery-'));
  process.env.AWWAL_GATEWAY_DATA_FILE = join(directory, 'gateway.json');
  const { loadPersistentStore, persistAuthState, db } = await import('../lib/sharedState.js');
  await loadPersistentStore();
  // Read the live binding after initialization.
  const state = await import('../lib/sharedState.js');
  const original = state.pairingStore.persist;
  let attempts = 0;
  state.pairingStore.persist = async (snapshot) => {
    attempts += 1;
    if (attempts === 1) throw new Error('temporary storage outage');
    return original(snapshot);
  };
  try {
    const first = persistAuthState();
    db.gatewayIdentity.gatewayId = 'recovered-gateway';
    const second = persistAuthState();
    await assert.rejects(first, /temporary storage outage/);
    await second;
    assert.equal(attempts, 2);
    const saved = JSON.parse(await readFile(process.env.AWWAL_GATEWAY_DATA_FILE, 'utf8'));
    assert.equal(saved.gatewayIdentity.gatewayId, 'recovered-gateway');
  } finally {
    state.pairingStore.persist = original;
    await rm(directory, { recursive: true, force: true });
  }
});
