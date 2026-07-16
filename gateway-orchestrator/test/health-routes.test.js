import test from 'node:test';
import assert from 'node:assert/strict';
import express from 'express';
import { registerHealthRoutes } from '../lib/healthRoutes.js';

const startHarness = ({ store = { kind: 'json' }, hermesEnabled = true, upstreamHealthy = true } = {}) => {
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
      checks: { store: true, hermes: true, openclaw: true }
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
    assert.deepEqual(await response.json(), {
      status: 'not_ready',
      checks: { store: false, hermes: false, openclaw: true }
    });
  } finally {
    server.close();
  }
});
