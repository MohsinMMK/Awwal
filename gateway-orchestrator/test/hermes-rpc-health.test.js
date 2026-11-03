import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import http from 'node:http';
import test from 'node:test';
import { WebSocketServer } from 'ws';
import { probeHermesRpcHealth, probeHermesRpcReady } from '../lib/hermesRpcHealth.js';

const fixture = JSON.parse(readFileSync(
  new URL('./fixtures/hermes-tui-rpc-v2026.8.3.json', import.meta.url),
  'utf8'
));

test('concurrent Hermes readiness probes share one RPC connection', async (t) => {
  const server = http.createServer();
  const wss = new WebSocketServer({ server, path: '/api/ws' });
  let connections = 0;
  wss.on('connection', (ws) => {
    connections += 1;
    ws.send(JSON.stringify(fixture.gatewayReady));
    ws.on('message', (raw) => {
      const request = JSON.parse(String(raw));
      if (request.method === 'commands.catalog') {
        ws.send(JSON.stringify({ jsonrpc: '2.0', id: request.id, result: fixture.commandsCatalogResult }));
      }
    });
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  t.after(() => new Promise((resolve) => {
    wss.close();
    server.close(resolve);
  }));

  const bridge = {
    enabled: true,
    rpcUrl: `ws://127.0.0.1:${server.address().port}/api/ws`,
    rpcToken: 'health-probe-token'
  };
  const results = await Promise.all([
    probeHermesRpcReady(bridge, { force: true }),
    probeHermesRpcReady(bridge, { force: true }),
    probeHermesRpcReady(bridge, { force: true })
  ]);

  assert.deepEqual(results, [true, true, true]);
  assert.equal(connections, 1);
  assert.equal(await probeHermesRpcReady(bridge), true);
  assert.equal(connections, 1);
});

test('the detail probe reports latency, the cached flag and error codes', async (t) => {
  const server = http.createServer();
  const wss = new WebSocketServer({ server, path: '/api/ws' });
  wss.on('connection', (ws) => {
    ws.on('message', (raw) => {
      const request = JSON.parse(String(raw));
      if (request.method === 'commands.catalog') {
        ws.send(JSON.stringify({ jsonrpc: '2.0', id: request.id, result: fixture.commandsCatalogResult }));
      }
    });
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  t.after(() => new Promise((resolve) => {
    wss.close();
    server.close(resolve);
  }));
  const bridge = { enabled: true, rpcUrl: `ws://127.0.0.1:${server.address().port}/api/ws`, rpcToken: 'detail-probe-token' };
  const fresh = await probeHermesRpcHealth(bridge, { force: true });
  assert.equal(fresh.ready, true);
  assert.equal(fresh.cached, false);
  assert.equal(fresh.errorCode, null);
  assert.ok(Number.isFinite(fresh.latencyMs));
  assert.ok(Date.parse(fresh.checkedAt));
  const cached = await probeHermesRpcHealth(bridge);
  assert.equal(cached.cached, true);
  assert.equal(cached.checkedAt, fresh.checkedAt);

  const unreachable = await probeHermesRpcHealth({ enabled: true, rpcUrl: 'ws://127.0.0.1:9/api/ws', rpcToken: 'x' }, { force: true, timeoutMs: 1000 });
  assert.equal(unreachable.ready, false);
  assert.equal(unreachable.errorCode, 'RPC_UNAVAILABLE');
  assert.deepEqual(await probeHermesRpcHealth({ enabled: false }), { ready: true, latencyMs: null, checkedAt: null, cached: false, errorCode: null });
  assert.equal((await probeHermesRpcHealth({ enabled: true, rpcUrl: '', rpcToken: '' })).errorCode, 'NOT_CONFIGURED');
});
