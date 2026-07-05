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
  app.use(express.json({ limit: '2mb' }));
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

const collectSseFrames = async (response) => {
  const text = await response.text();
  return text
    .split('\n\n')
    .map((chunk) => chunk.trim())
    .filter((chunk) => chunk.startsWith('data:'))
    .map((chunk) => JSON.parse(chunk.slice(5).trim()));
};

let hermesUpstream;
let openclawUpstream;
let hermesBridgeApp;
let openclawBridgeApp;
let lastHermesBody = null;

before(async () => {
  hermesUpstream = await startFakeUpstream((req, res) => {
    if (req.url === '/v1/chat/completions' && req.method === 'POST') {
      let body = '';
      req.on('data', (chunk) => {
        body += chunk;
      });
      req.on('end', () => {
        lastHermesBody = body ? JSON.parse(body) : null;
      });
      res.writeHead(200, {
        'Content-Type': 'text/event-stream',
        'Cache-Control': 'no-cache',
        Connection: 'keep-alive'
      });
      res.write('event: hermes.tool.progress\n');
      res.write('data: {"tool":"terminal","detail":"ls -la"}\n\n');
      res.write('data: {"choices":[{"delta":{"content":"Hello from Hermes"}}]}\n\n');
      res.write('data: [DONE]\n\n');
      res.end();
      return;
    }
    res.writeHead(404);
    res.end();
  });

  openclawUpstream = await startFakeUpstream((req, res) => {
    if (req.url === '/v1/chat/completions' && req.method === 'POST') {
      res.writeHead(200, {
        'Content-Type': 'text/event-stream',
        'Cache-Control': 'no-cache',
        Connection: 'keep-alive'
      });
      res.write('data: {"choices":[{"delta":{"content":"Hello from OpenClaw"}}]}\n\n');
      res.write('data: [DONE]\n\n');
      res.end();
      return;
    }
    res.writeHead(404);
    res.end();
  });

  hermesBridgeApp = await mountBridgeApp(createHermesBridge({
    bridgeKey: BRIDGE_KEY,
    upstreamUrl: hermesUpstream.url,
    upstreamKey: 'upstream-key',
    requestTimeoutMs: 5000
  }));

  openclawBridgeApp = await mountBridgeApp(createOpenclawBridge({
    bridgeKey: BRIDGE_KEY,
    upstreamUrl: openclawUpstream.url,
    upstreamKey: 'upstream-key',
    requestTimeoutMs: 5000
  }));
});

after(async () => {
  await hermesBridgeApp.close();
  await openclawBridgeApp.close();
  await hermesUpstream.close();
  await openclawUpstream.close();
});

test('hermes bridge rejects missing auth', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/manifest`);
  assert.equal(response.status, 401);
});

test('hermes bridge returns manifest', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/manifest`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const manifest = await response.json();
  assert.equal(manifest.agentId, 'hermes');
  assert.equal(manifest.type, 'hermes');
  assert.ok(manifest.frameSchema.includes('TEXT_FRAME'));
});

test('hermes bridge streams mapped frames', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/stream?prompt=run%20tests&sessionId=s1`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const frames = await collectSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.activity === 'terminal'));
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && frame.payload.text.includes('Hello from Hermes')));
});

test('hermes bridge post stream forwards attachment context upstream', async () => {
  lastHermesBody = null;
  const response = await fetch(`${hermesBridgeApp.baseUrl}/stream`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${BRIDGE_KEY}`,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({
      prompt: 'inspect attached receipt',
      sessionId: 's-upload',
      attachments: [
        {
          id: 'receipt',
          displayName: 'receipt.jpg',
          mimeType: 'image/jpeg',
          kind: 'image',
          sizeBytes: 7,
          dataBase64: 'cmVjZWlwdA=='
        }
      ]
    })
  });
  assert.equal(response.status, 200);
  const frames = await collectSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME'));
  assert.equal(lastHermesBody.messages[0].content, 'inspect attached receipt');
  assert.equal(lastHermesBody.metadata.awwal.attachments[0].displayName, 'receipt.jpg');
  assert.equal(lastHermesBody.metadata.awwal.attachments[0].dataBase64, 'cmVjZWlwdA==');
});

test('openclaw bridge streams mapped frames', async () => {
  const response = await fetch(`${openclawBridgeApp.baseUrl}/stream?prompt=inspect%20repo&sessionId=s2`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const frames = await collectSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && frame.payload.text.includes('Hello from OpenClaw')));
});

test('bridge greeting shortcut avoids upstream call', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/stream?prompt=hi&sessionId=s3`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  const frames = await collectSseFrames(response);
  assert.equal(frames.length, 1);
  assert.equal(frames[0].type, 'TEXT_FRAME');
  assert.match(frames[0].payload.text, /Hermes/i);
});
