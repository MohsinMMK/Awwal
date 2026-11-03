import assert from 'node:assert/strict';
import http from 'node:http';
import express from 'express';
import { after, before, test } from 'node:test';
import { createHermesBridge, createOpenclawBridge } from '../adapters/index.js';

const BRIDGE_KEY = 'test-bridge-key';

const startFakeUpstream = (handler) => new Promise((resolve) => {
  const server = http.createServer(handler);
  server.listen(0, '127.0.0.1', () => {
    const { port } = server.address();
    resolve({
      url: `http://127.0.0.1:${port}`,
      close: () => new Promise((done) => server.close(done))
    });
  });
});

const mountBridgeApp = (bridge) => {
  const app = express();
  app.use('/agents/test', bridge);
  return new Promise((resolve) => {
    const server = app.listen(0, '127.0.0.1', () => {
      const { port } = server.address();
      resolve({
        baseUrl: `http://127.0.0.1:${port}/agents/test`,
        close: () => new Promise((done) => server.close(done))
      });
    });
  });
};

const collectSseFrames = async (response) => (await response.text())
  .split('\n\n')
  .map((chunk) => chunk.trim())
  .filter((chunk) => chunk.startsWith('data:'))
  .map((chunk) => JSON.parse(chunk.slice(5).trim()));

let upstream;
let openclawApp;
let unconfiguredHermesApp;

before(async () => {
  upstream = await startFakeUpstream((req, res) => {
    if (req.url === '/v1/chat/completions' && req.method === 'POST') {
      res.writeHead(200, { 'Content-Type': 'text/event-stream' });
      res.write('data: {"choices":[{"delta":{"content":"Hello from OpenClaw"}}]}\r\n\r\n');
      res.write('data: {"choices":[{"delta":{"content":" final chunk"}}]}');
      res.end();
      return;
    }
    res.writeHead(404);
    res.end();
  });
  openclawApp = await mountBridgeApp(createOpenclawBridge({
    bridgeKey: BRIDGE_KEY,
    upstreamUrl: upstream.url,
    upstreamKey: 'upstream-key',
    requestTimeoutMs: 5_000
  }));
  unconfiguredHermesApp = await mountBridgeApp(createHermesBridge({ bridgeKey: BRIDGE_KEY }));
});

after(async () => {
  await openclawApp.close();
  await unconfiguredHermesApp.close();
  await upstream.close();
});

test('agent bridges reject missing bridge authentication', async () => {
  assert.equal((await fetch(`${openclawApp.baseUrl}/manifest`)).status, 401);
  assert.equal((await fetch(`${unconfiguredHermesApp.baseUrl}/manifest`)).status, 401);
});

test('Hermes fails closed when native RPC is not configured', async () => {
  const manifest = await fetch(`${unconfiguredHermesApp.baseUrl}/manifest`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(manifest.status, 200);
  const payload = await manifest.json();
  assert.deepEqual(payload.commands, []);
  assert.equal(payload.statusDetail, 'Live manifest probe failed.');

  const stream = await fetch(`${unconfiguredHermesApp.baseUrl}/stream?prompt=hi&sessionId=s1`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  const frames = await collectSseFrames(stream);
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.state === 'FAILED'));
  assert.equal(frames.some((frame) => frame.payload?.activity === 'Hermes run submitted'), false);
});

test('unrelated OpenClaw bridge remains OpenAI-compatible', async () => {
  const response = await fetch(`${openclawApp.baseUrl}/stream?prompt=inspect&sessionId=s2`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const frames = await collectSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && frame.payload.text.includes('Hello from OpenClaw')));
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && frame.payload.text.includes('final chunk')));
});

test('OpenClaw does not advertise or fabricate unsupported actions and commands', async () => {
  const manifestResponse = await fetch(`${openclawApp.baseUrl}/manifest`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(manifestResponse.status, 200);
  const manifest = await manifestResponse.json();
  assert.equal(manifest.runtimeCapabilities.actions, false);
  assert.equal(manifest.runtimeCapabilities.commands, false);
  assert.deepEqual(manifest.commands, []);

  const actionResponse = await fetch(`${openclawApp.baseUrl}/action`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${BRIDGE_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({ action: 'book_flight', payload: {} })
  });
  assert.equal(actionResponse.status, 501);
  assert.equal((await actionResponse.json()).success, false);

  const commandResponse = await fetch(`${openclawApp.baseUrl}/commands/execute`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${BRIDGE_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({ command: 'start', rawText: '/start' })
  });
  assert.equal(commandResponse.status, 404);
  assert.equal((await commandResponse.json()).success, false);
});

test('bridges without a rewind hook answer 501 REWIND_UNSUPPORTED; unconfigured Hermes fails closed', async () => {
  const body = JSON.stringify({ turns: 1, expectedLastUserMessageId: 'hermes_abc', clientRequestId: 'rw_0123456789' });
  const headers = { Authorization: `Bearer ${BRIDGE_KEY}`, 'Content-Type': 'application/json' };
  const openclaw = await fetch(`${openclawApp.baseUrl}/sessions/s1/rewind`, { method: 'POST', headers, body });
  assert.equal(openclaw.status, 501);
  const unsupported = await openclaw.json();
  assert.equal(unsupported.success, false);
  assert.equal(unsupported.code, 'REWIND_UNSUPPORTED');

  const hermes = await fetch(`${unconfiguredHermesApp.baseUrl}/sessions/s1/rewind`, { method: 'POST', headers, body });
  assert.equal(hermes.status, 502);
  assert.equal((await hermes.json()).code, 'REWIND_FAILED');
});
