import test from 'node:test';
import { createMemoryStore } from '../store/memoryStore.js';
import { exerciseSessionLifecycle } from './fixtures/session-lifecycle.js';

test('logout verifies the current refresh secret and invalidates access immediately', async () => {
  await exerciseSessionLifecycle(createMemoryStore());
});
