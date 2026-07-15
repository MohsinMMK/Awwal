import { config } from '../config.js';
import { createMemoryStore } from './memoryStore.js';
import { createPostgresStore } from './postgresStore.js';

export const createCloudStore = async () => {
  const store = config.databaseUrl ? createPostgresStore(config.databaseUrl) : createMemoryStore();
  await store.init();
  return store;
};
