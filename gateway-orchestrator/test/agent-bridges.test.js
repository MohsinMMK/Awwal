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

before(async () => {
  hermesUpstream = await startFakeUpstream((req, res) => {
    if (req.url === '/v1/capabilities' && req.method === 'GET') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ features: ['run_submission', 'run_events_sse', 'run_stop', 'approval_request', 'sessions', 'memory'] }));
      return;
    }
    if (req.url === '/health/detailed' && req.method === 'GET') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ status: 'ok', version: 'test-hermes' }));
      return;
    }
    if (req.url === '/v1/toolsets' && req.method === 'GET') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ data: [{ name: 'terminal', enabled: true }] }));
      return;
    }
    if (req.url === '/v1/skills' && req.method === 'GET') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ data: [{ name: 'debug', description: 'Debug code' }] }));
      return;
    }
    if (req.url === '/api/sessions' && req.method === 'GET') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ sessions: [{ id: 's-live', title: 'Live Hermes', status: 'active', metadata: { token: 'session-secret', safe: 'visible' } }] }));
      return;
    }
    if (req.url === '/v1/runs' && req.method === 'POST') {
      let body = '';
      req.on('data', (chunk) => { body += chunk; });
      req.on('end', () => {
        const prompt = JSON.parse(body || '{}').prompt || '';
        const id = prompt.includes('events missing')
          ? 'run-events-missing'
          : prompt.includes('interrupt') ? 'run-interrupted' : 'run-123';
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ id }));
      });
      return;
    }
    if (req.url === '/v1/runs/run-123/events' && req.method === 'GET') {
      res.writeHead(200, {
        'Content-Type': 'text/event-stream',
        'Cache-Control': 'no-cache',
        Connection: 'keep-alive'
      });
      res.write('event: reasoning.available\n');
      res.write('data: {"event_id":"evt-reason","summary":"Planning"}\n\n');
      res.write('event: tool.started\n');
      res.write('data: {"event_id":"evt-tool","tool":"terminal","detail":"ls -la"}\n\n');
      res.write('event: approval.request\n');
      res.write('data: {"event_id":"approve-1","message":"Run command?","choices":[{"id":"approve","label":"Approve"}],"metadata":{"apiKey":"approval-secret","safe":"visible"}}\n\n');
      res.write('event: message.delta\n');
      res.write('data: {"text":"Hello from Hermes Runs"}\n\n');
      res.write('event: run.completed\n');
      res.write('data: {"message":"done"}\n\n');
      res.end();
      return;
    }
    if (req.url === '/v1/runs/run-interrupted/events' && req.method === 'GET') {
      res.writeHead(200, {
        'Content-Type': 'text/event-stream',
        'Cache-Control': 'no-cache',
        Connection: 'keep-alive'
      });
      res.write('event: message.delta\n');
      res.write('data: {"text":"Partial response"}\n\n');
      res.end();
      return;
    }
    if (req.url === '/v1/runs/run-123' && req.method === 'GET') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({
        id: 'run-123',
        status: 'completed',
        output: 'Final response from run status',
        updated_at: '2026-07-15T00:00:00Z',
        apiKey: 'must-not-leak'
      }));
      return;
    }
    if (req.url === '/v1/runs/run-123/approval' && req.method === 'POST') {
      req.resume();
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ success: true }));
      return;
    }
    if (req.url === '/v1/runs/run-123/stop' && req.method === 'POST') {
      req.resume();
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ success: true }));
      return;
    }
    if (req.url === '/v1/chat/completions' && req.method === 'POST') {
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

test('hermes bridge returns manifest with live runtime capabilities', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/manifest`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const manifest = await response.json();
  assert.equal(manifest.agentId, 'hermes');
  assert.equal(manifest.type, 'hermes');
  assert.ok(manifest.frameSchema.includes('TEXT_FRAME'));
  assert.equal(manifest.runtimeCapabilities.runs, true);
  assert.equal(manifest.runtimeCapabilities.runEventsSse, true);
  assert.equal(manifest.runtimeCapabilities.approvals, true);
  assert.ok(manifest.commands.some((command) => command.name === 'sessions'));
});

test('hermes bridge prefers Runs API and maps runtime frames', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/stream?prompt=run%20tests&sessionId=s1`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const frames = await collectSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.activity === 'Hermes run submitted' && frame.payload.runId === 'run-123'));
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.category === 'reasoning'));
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.category === 'tool' && frame.payload.toolName === 'terminal'));
  const approvalFrame = frames.find((frame) => frame.type === 'ACTION_FRAME' && frame.payload.kind === 'approval_request' && frame.payload.runId === 'run-123');
  assert.ok(approvalFrame);
  assert.equal(approvalFrame.payload.metadata.apiKey, '[redacted]');
  assert.equal(approvalFrame.payload.metadata.safe, 'visible');
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && frame.payload.text.includes('Hello from Hermes Runs')));
  assert.ok(!frames.some((frame) => JSON.stringify(frame).includes('[object Object]')));
});

test('hermes bridge marks a closed nonterminal event stream as reconnectable', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/stream?prompt=interrupt%20stream&sessionId=s1`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const frames = await collectSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && frame.payload.text === 'Partial response'));
  assert.ok(frames.some((frame) => (
    frame.type === 'THOUGHT_FRAME' &&
    frame.payload.state === 'RUNNING' &&
    frame.payload.activity === 'Hermes stream interrupted' &&
    frame.payload.runId === 'run-interrupted'
  )));
  assert.equal(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.state === 'FAILED'), false);
  assert.equal(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.state === 'SUCCESS'), false);
});

test('hermes bridge never resubmits through chat fallback after a run id exists', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/stream?prompt=events%20missing&sessionId=s1`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const frames = await collectSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.runId === 'run-events-missing'));
  assert.ok(frames.some((frame) => (
    frame.type === 'THOUGHT_FRAME' &&
    frame.payload.state === 'RUNNING' &&
    frame.payload.activity === 'Hermes stream interrupted'
  )));
  assert.equal(frames.some((frame) => frame.type === 'TEXT_FRAME' && frame.payload.text.includes('Hello from Hermes')), false);
});

test('hermes bridge exposes safe authenticated run status', async () => {
  const unauthenticated = await fetch(`${hermesBridgeApp.baseUrl}/runs/run-123`);
  assert.equal(unauthenticated.status, 401);

  const response = await fetch(`${hermesBridgeApp.baseUrl}/runs/run-123`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const payload = await response.json();
  assert.equal(payload.runId, 'run-123');
  assert.equal(payload.status, 'completed');
  assert.equal(payload.terminal, true);
  assert.equal(payload.output, 'Final response from run status');
  assert.equal(payload.apiKey, undefined);
});

test('hermes bridge preserves not-found status without exposing upstream details', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/runs/missing-run`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 404);
  assert.deepEqual(await response.json(), { success: false, error: 'Run not found.' });
});

test('openclaw bridge streams mapped frames', async () => {
  const response = await fetch(`${openclawBridgeApp.baseUrl}/stream?prompt=inspect%20repo&sessionId=s2`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const frames = await collectSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && frame.payload.text.includes('Hello from OpenClaw')));
});

test('hermes bridge proxies approval and stop actions to Runs API', async () => {
  const approveResponse = await fetch(`${hermesBridgeApp.baseUrl}/action`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${BRIDGE_KEY}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({
      action: 'approval.respond',
      sessionId: 's1',
      payload: { runId: 'run-123', approvalId: 'approve-1', decision: 'approve' }
    })
  });
  assert.equal(approveResponse.status, 200);
  assert.equal((await approveResponse.json()).success, true);

  const stopResponse = await fetch(`${hermesBridgeApp.baseUrl}/action`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${BRIDGE_KEY}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ action: 'run.stop', sessionId: 's1', payload: { runId: 'run-123' } })
  });
  assert.equal(stopResponse.status, 200);
  assert.equal((await stopResponse.json()).success, true);
});

test('hermes bridge exposes live sessions', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/sessions`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  assert.equal(response.status, 200);
  const payload = await response.json();
  assert.equal(payload.sessions[0].sessionId, 's-live');
  assert.equal(payload.sessions[0].metadata.token, '[redacted]');
  assert.equal(payload.sessions[0].metadata.safe, 'visible');
});

test('bridge greeting prompts use upstream runs stream instead of fake connected shortcut', async () => {
  const response = await fetch(`${hermesBridgeApp.baseUrl}/stream?prompt=hi&sessionId=s3`, {
    headers: { Authorization: `Bearer ${BRIDGE_KEY}` }
  });
  const frames = await collectSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.activity === 'Hermes run submitted'));
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME' && frame.payload.text.includes('Hello from Hermes Runs')));
});
