import { createCloudApp } from './app.js';
import { config, validateRuntimeConfig } from './config.js';
import { createCloudStore } from './store/index.js';

const start = async () => {
  validateRuntimeConfig();
  const store = await createCloudStore();
  const { app } = createCloudApp({ config, store });
  const server = app.listen(config.port, '0.0.0.0', () => {
    console.log(`Awwal Cloud listening on port ${config.port} with ${store.kind} storage.`);
  });
  const shutdown = async () => {
    server.close(async () => {
      await store.close();
      process.exit(0);
    });
  };
  process.on('SIGTERM', shutdown);
  process.on('SIGINT', shutdown);
};

start().catch((error) => {
  console.error('[awwal-cloud] startup failed:', error.message);
  process.exit(1);
});
