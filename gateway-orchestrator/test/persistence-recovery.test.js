import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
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

test('background saves queued before a write starts share one write of the latest state', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'awwal-persist-coalesce-'));
  process.env.AWWAL_GATEWAY_DATA_FILE = join(directory, 'gateway.json');
  const { loadPersistentStore } = await import('../lib/sharedState.js');
  await loadPersistentStore();
  const state = await import('../lib/sharedState.js');
  const original = state.pairingStore.persist;
  const seen = [];
  state.pairingStore.persist = async (snapshot) => { seen.push(snapshot.gatewayIdentity.gatewayId); };
  try {
    for (let index = 0; index < 50; index += 1) {
      state.db.gatewayIdentity.gatewayId = `gateway-${index}`;
      state.savePersistentStore();
    }
    await state.persistAuthState();
    assert.deepEqual(seen, ['gateway-49', 'gateway-49']);
    state.savePersistentStore();
    await state.persistAuthState();
    assert.equal(seen.length, 4, 'a later save still writes');
  } finally {
    state.pairingStore.persist = original;
    await rm(directory, { recursive: true, force: true });
  }
});

test('an unreadable store stops startup and is left untouched', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'awwal-persist-corrupt-'));
  const file = join(directory, 'gateway.json');
  await writeFile(file, '{"version":7,"devices":[');
  const { createFileStore } = await import('../store/fileStore.js');
  try {
    const store = createFileStore(file);
    await assert.rejects(store.load({ pairingTokens: new Map(), agents: new Map() }, {}), /Refusing to start/);
    assert.equal(await readFile(file, 'utf8'), '{"version":7,"devices":[');
  } finally {
    await rm(directory, { recursive: true, force: true });
  }
});
