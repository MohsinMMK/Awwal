import assert from 'node:assert/strict';
import { mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';
import { createFileStore } from '../store/fileStore.js';

const state = () => ({
  pairingTokens: new Map(),
  agents: new Map(),
  auditEvents: [],
  setupCodes: new Map(),
  devices: new Map(),
  usedGrants: new Map(),
  localSetupCodes: new Map(),
  hermesSessionBindings: new Map(),
  gatewayIdentity: { gatewayId: '', ownerAccountId: '', enrolledAt: null }
});

test('JSON store preserves canonical Hermes session binding metadata', async () => {
  const dir = await mkdtemp(join(tmpdir(), 'awwal-hermes-bindings-'));
  const file = join(dir, 'gateway.json');
  const store = createFileStore(file);
  const source = state();
  source.hermesSessionBindings.set('legacy-phone-session', {
    aliasId: 'legacy-phone-session',
    storedSessionId: '20260716_native',
    liveSessionId: 'live-ab12',
    title: 'Telegram handoff',
    source: 'telegram',
    connectionState: 'reconnecting',
    parentSessionId: '20260715_parent',
    createdAt: 100,
    updatedAt: 200
  });
  try {
    await store.persist(source);
    const restored = state();
    await store.load(restored, { sanitizeCapabilities: (value) => value || [] });
    assert.deepEqual(restored.hermesSessionBindings.get('legacy-phone-session'), source.hermesSessionBindings.get('legacy-phone-session'));
  } finally {
    await rm(dir, { recursive: true, force: true });
  }
});
