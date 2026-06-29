import { config } from '../config.js';
import { createFileStore } from './fileStore.js';
import { createPostgresStore } from './postgresStore.js';

export async function createPairingTokenStore() {
  if (config.databaseUrl) {
    const store = createPostgresStore(config.databaseUrl);
    await store.init();
    return store;
  }
  return createFileStore(config.gatewayDataFile);
}