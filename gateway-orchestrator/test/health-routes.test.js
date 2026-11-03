import test from 'node:test';
import assert from 'node:assert/strict';
import express from 'express';
import { registerHealthRoutes } from '../lib/healthRoutes.js';

const startHarness = ({ store = { kind: 'json', healthCheck: async () => true }, hermesEnabled = true, upstreamHealthy = true } = {}) => {
  const app = express();
  registerHealthRoutes(app, {
    config: {
      hermesBridge: { enabled: hermesEnabled, rpcUrl: 'ws://hermes:8642/api/ws', rpcToken: 'test-token' },
      openclawBridge: { enabled: false, upstreamUrl: '' }
    },
    getStore: () => store,
    fetchWithTimeout: async () => ({ ok: upstreamHealthy }),
    hermesRpcProbe: async () => upstreamHealthy
  });
  const server = app.listen(0);
  return { server, baseUrl: `http://127.0.0.1:${server.address().port}` };
};

test('healthz reports gateway liveness without authentication', async () => {
  const { server, baseUrl } = startHarness();
  try {
    const response = await fetch(`${baseUrl}/healthz`);
    assert.equal(response.status, 200);
    assert.deepEqual(await response.json(), { status: 'ok', service: 'awwal-gateway' });
  } finally {
    server.close();
  }
});

test('readyz reports initialized storage and healthy enabled bridges', async () => {
  const { server, baseUrl } = startHarness();
  try {
    const response = await fetch(`${baseUrl}/readyz`);
    assert.equal(response.status, 200);
    assert.deepEqual(await response.json(), {
      status: 'ready',
      checks: { draining: true, store: true, hermes: true, openclaw: true }
    });
  } finally {
    server.close();
  }
});

test('readyz returns 503 when storage or an enabled bridge is unavailable', async () => {
  const { server, baseUrl } = startHarness({ store: null, upstreamHealthy: false });
  try {
    const response = await fetch(`${baseUrl}/readyz`);
    assert.equal(response.status, 503);
    assert.equal(response.headers.get('retry-after'), '5');
    assert.deepEqual(await response.json(), {
      status: 'not_ready',
      checks: { draining: true, store: false, hermes: false, openclaw: true },
      retryAfterSeconds: 5
    });
  } finally {
    server.close();
  }
});

test('readyz returns 503 while the gateway is draining', async () => {
  let draining = false;
  const app = express();
  registerHealthRoutes(app, {
    config: {
      hermesBridge: { enabled: false },
      openclawBridge: { enabled: false }
    },
    getStore: () => ({ kind: 'json', healthCheck: async () => true }),
    isDraining: () => draining,
    fetchWithTimeout: async () => ({ ok: true })
  });
  const server = app.listen(0);
  const baseUrl = `http://127.0.0.1:${server.address().port}`;
  try {
    draining = true;
    const response = await fetch(`${baseUrl}/readyz`);
    assert.equal(response.status, 503);
    assert.equal(response.headers.get('retry-after'), '10');
    assert.equal((await response.json()).checks.draining, false);
  } finally {
    server.close();
  }
});


test('readyz detects a storage outage after successful initialization', async () => {
  const { server, baseUrl } = startHarness({
    store: { kind: 'postgres', healthCheck: async () => { throw new Error('database unavailable'); } }
  });
  try {
    const response = await fetch(`${baseUrl}/readyz`);
    assert.equal(response.status, 503);
    assert.equal((await response.json()).checks.store, false);
  } finally {
    server.close();
  }
});

test('readyz uses the OpenClaw detail probe and keeps the boolean check shape', async () => {
  const app = express();
  registerHealthRoutes(app, {
    config: {
      hermesBridge: { enabled: false },
      openclawBridge: { enabled: true, upstreamUrl: 'http://127.0.0.1:18789' }
    },
    getStore: () => ({ kind: 'json', healthCheck: async () => true }),
    fetchWithTimeout: async () => ({ ok: false })
  });
  const server = app.listen(0);
  try {
    const response = await fetch(`http://127.0.0.1:${server.address().port}/readyz`);
    assert.equal(response.status, 503);
    assert.deepEqual((await response.json()).checks, { draining: true, store: true, hermes: true, openclaw: false });
  } finally {
    server.close();
  }
});
