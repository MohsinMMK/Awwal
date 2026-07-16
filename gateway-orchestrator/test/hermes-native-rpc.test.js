import assert from 'node:assert/strict';
import http from 'node:http';
import express from 'express';
import { readFileSync } from 'node:fs';
import { after, before, test } from 'node:test';
import { WebSocketServer } from 'ws';
import { createHermesBridge } from '../adapters/hermesBridge.js';
import { db } from '../lib/sharedState.js';

const BRIDGE_KEY = 'native-bridge-key';
const RPC_TOKEN = 'native-rpc-secret';
const stableFixture = JSON.parse(readFileSync(
  new URL('./fixtures/hermes-tui-rpc-v2026.7.7.2.json', import.meta.url),
  'utf8'
));

const collectSseFrames = async (response) => (await response.text())
  .split('\n\n')
  .map((chunk) => chunk.trim())
  .filter((chunk) => chunk.startsWith('data:'))
  .map((chunk) => JSON.parse(chunk.slice(5).trim()));

const startHermesRpcMock = () => new Promise((resolve) => {
  const server = http.createServer();
  const wss = new WebSocketServer({ server, path: '/api/ws' });
  const state = {
    connections: 0,
    promptSubmissions: 0,
    tokens: [],
    sessions: new Map(),
    liveToStored: new Map(),
    nextSession: 1,
    approvalChoices: [],
    interrupted: []
  };

  const response = (ws, id, result) => ws.send(JSON.stringify({ jsonrpc: '2.0', id, result }));
  const error = (ws, id, code, message) => ws.send(JSON.stringify({ jsonrpc: '2.0', id, error: { code, message } }));
  const event = (ws, type, sessionId, payload = {}) => ws.send(JSON.stringify({
    jsonrpc: '2.0',
    method: 'event',
    params: { type, session_id: sessionId, payload }
  }));

  wss.on('connection', (ws, req) => {
    state.connections += 1;
    state.tokens.push(new URL(req.url, 'http://localhost').searchParams.get('token'));
    ws.send(JSON.stringify(stableFixture.gatewayReady));
    ws.on('message', (raw) => {
      const request = JSON.parse(String(raw));
      const params = request.params || {};
      if (request.method === 'session.create') {
        const index = state.nextSession++;
        const live = `live-${index}`;
        const stored = `stored-${index}`;
        state.liveToStored.set(live, stored);
        state.sessions.set(stored, { id: stored, title: params.title || `Session ${index}`, messages: [] });
        response(ws, request.id, {
          ...stableFixture.sessionCreateResult,
          session_id: live,
          stored_session_id: stored
        });
        return;
      }
      if (request.method === 'session.list') {
        response(ws, request.id, {
          sessions: Array.from(state.sessions.values()).map((session) => ({
            ...stableFixture.sessionListResult.sessions[0],
            id: session.id,
            title: session.title,
            preview: session.messages.at(-1)?.text || '',
            message_count: session.messages.length
          }))
        });
        return;
      }
      if (request.method === 'session.activate') {
        const stored = state.liveToStored.get(params.session_id);
        if (!stored) return error(ws, request.id, 4001, 'session not found');
        response(ws, request.id, { session_id: params.session_id, session_key: stored, running: false });
        return;
      }
      if (request.method === 'session.resume') {
        if (params.session_id === 'stored-rotate') {
          const live = 'live-resumed-stored-rotated';
          state.liveToStored.set(live, 'stored-rotated');
          state.sessions.set('stored-rotated', { id: 'stored-rotated', title: 'Compressed tip', messages: [] });
          response(ws, request.id, {
            session_id: live,
            session_key: 'stored-rotated',
            resumed: 'stored-rotate',
            messages: []
          });
          return;
        }
        if (!state.sessions.has(params.session_id)) return error(ws, request.id, 4007, 'session not found');
        const live = `live-resumed-${params.session_id}`;
        state.liveToStored.set(live, params.session_id);
        response(ws, request.id, {
          session_id: live,
          session_key: params.session_id,
          resumed: params.session_id,
          messages: state.sessions.get(params.session_id).messages
        });
        return;
      }
      if (request.method === 'session.history') {
        const stored = state.liveToStored.get(params.session_id);
        const messages = state.sessions.get(stored)?.messages || [];
        response(ws, request.id, { count: messages.length, messages });
        return;
      }
      if (request.method === 'session.branch') {
        const parent = state.liveToStored.get(params.session_id);
        const live = `live-branch-${state.nextSession++}`;
        const stored = `stored-branch-${state.nextSession}`;
        const title = params.name || 'Phone session (branch)';
        const messages = [...(state.sessions.get(parent)?.messages || [])];
        state.liveToStored.set(live, stored);
        state.sessions.set(stored, { id: stored, title, messages });
        response(ws, request.id, { session_id: live, title, parent });
        return;
      }
      if (request.method === 'commands.catalog') {
        response(ws, request.id, stableFixture.commandsCatalogResult);
        return;
      }
      if (request.method === 'complete.slash') {
        response(
          ws,
          request.id,
          params.text.startsWith('/model ')
            ? stableFixture.argumentCompletionResult
            : stableFixture.completionResult
        );
        return;
      }
      if (request.method === 'slash.exec') {
        if (params.command.startsWith('debug-skill')) {
          error(ws, request.id, 4018, 'skill command: use command.dispatch for /debug-skill');
        } else {
          response(ws, request.id, { output: `native output: /${params.command}` });
        }
        return;
      }
      if (request.method === 'command.dispatch') {
        response(ws, request.id, {
          ...stableFixture.skillDispatchResult,
          name: params.name,
          message: `Use skill ${params.name}: ${params.arg}`
        });
        return;
      }
      if (request.method === 'prompt.submit') {
        state.promptSubmissions += 1;
        const stored = state.liveToStored.get(params.session_id);
        const session = state.sessions.get(stored);
        session.messages.push({ role: 'user', text: params.text });
        response(ws, request.id, stableFixture.promptSubmitResult);
        if (params.text === 'disconnect once') {
          setImmediate(() => ws.close());
          return;
        }
        setImmediate(() => {
          for (const frame of stableFixture.promptEvents.slice(0, -1)) {
            event(ws, frame.type, params.session_id, frame.payload);
          }
          session.messages.push({ role: 'assistant', text: 'Hello from native Hermes' });
          const complete = stableFixture.promptEvents.at(-1);
          event(ws, complete.type, params.session_id, complete.payload);
        });
        return;
      }
      if (request.method === 'approval.respond') {
        state.approvalChoices.push(params.choice);
        response(ws, request.id, { resolved: true });
        return;
      }
      if (request.method === 'session.interrupt') {
        state.interrupted.push(params.session_id);
        response(ws, request.id, { status: 'interrupted' });
        return;
      }
      error(ws, request.id, -32601, `unknown ${request.method}`);
    });
  });

  server.listen(0, '127.0.0.1', () => {
    const { port } = server.address();
    resolve({
      url: `ws://127.0.0.1:${port}/api/ws`,
      state,
      close: () => new Promise((done) => {
        for (const client of wss.clients) client.terminate();
        wss.close(() => server.close(done));
      })
    });
  });
});

const mountBridge = (bridge) => {
  const app = express();
  app.use('/agents/hermes', bridge);
  return new Promise((resolve) => {
    const server = app.listen(0, '127.0.0.1', () => {
      const { port } = server.address();
      resolve({
        baseUrl: `http://127.0.0.1:${port}/agents/hermes`,
        close: () => new Promise((done) => {
          bridge.closeNativeRpc?.();
          server.close(done);
        })
      });
    });
  });
};

let rpcMock;
let bridgeApp;

before(async () => {
  db.hermesSessionBindings.clear();
  rpcMock = await startHermesRpcMock();
  bridgeApp = await mountBridge(createHermesBridge({
    bridgeKey: BRIDGE_KEY,
    upstreamUrl: '',
    upstreamKey: '',
    rpcUrl: rpcMock.url,
    rpcToken: RPC_TOKEN,
    requestTimeoutMs: 2_000
  }));
});

after(async () => {
  await bridgeApp.close();
  await rpcMock.close();
  db.hermesSessionBindings.clear();
});

const auth = { Authorization: `Bearer ${BRIDGE_KEY}` };

test('native Hermes uses query-token auth and exposes dynamic mobile commands', async () => {
  const response = await fetch(`${bridgeApp.baseUrl}/commands`, { headers: auth });
  assert.equal(response.status, 200);
  const payload = await response.json();
  assert.equal(rpcMock.state.tokens[0], RPC_TOKEN);
  assert.ok(payload.commands.some((command) => command.name === 'help' && command.aliases.includes('h')));
  assert.equal(payload.commands.find((command) => command.name === 'help').risk, 'normal');
  assert.equal(payload.commands.find((command) => command.name === 'help').surface, 'execute');
  assert.equal(payload.commands.find((command) => command.name === 'new').surface, 'new_session');
  assert.equal(payload.commands.find((command) => command.name === 'resume').surface, 'session_picker');
  assert.equal(payload.commands.find((command) => command.name === 'yolo').risk, 'dangerous');
  assert.equal(payload.commands.find((command) => command.name === 'logs').surface, 'unavailable');
});

test('native session contract exposes stored ids and stable history ids', async () => {
  const createdResponse = await fetch(`${bridgeApp.baseUrl}/sessions`, {
    method: 'POST',
    headers: { ...auth, 'Content-Type': 'application/json' },
    body: JSON.stringify({ title: 'Phone session' })
  });
  assert.equal(createdResponse.status, 201);
  const created = await createdResponse.json();
  assert.match(created.session.sessionId, /^stored-/);
  assert.equal(JSON.stringify(created).includes('live-'), false);

  const activated = await fetch(`${bridgeApp.baseUrl}/sessions/${created.session.sessionId}/activate`, {
    method: 'POST',
    headers: { ...auth, 'Content-Type': 'application/json' },
    body: '{}'
  });
  assert.equal(activated.status, 200);
  assert.equal((await activated.json()).session.sessionId, created.session.sessionId);

  const messages = await fetch(`${bridgeApp.baseUrl}/sessions/${created.session.sessionId}/messages?offset=0&limit=10`, { headers: auth });
  const history = await messages.json();
  assert.deepEqual(history.messages, []);
  assert.equal(history.hasMore, false);
});

test('resume updates the canonical binding when Hermes resolves a compressed continuation', async () => {
  db.hermesSessionBindings.set('phone-before-compress', {
    aliasId: 'phone-before-compress',
    storedSessionId: 'stored-rotate',
    liveSessionId: '',
    source: 'awwal',
    connectionState: 'disconnected',
    createdAt: Date.now(),
    updatedAt: Date.now()
  });
  const response = await fetch(`${bridgeApp.baseUrl}/sessions/stored-rotate/activate`, {
    method: 'POST',
    headers: { ...auth, 'Content-Type': 'application/json' },
    body: '{}'
  });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).session.sessionId, 'stored-rotated');
  assert.equal(db.hermesSessionBindings.get('phone-before-compress').storedSessionId, 'stored-rotated');
});

test('native command execution uses slash.exec then command.dispatch for skills', async () => {
  const completion = await fetch(`${bridgeApp.baseUrl}/commands/complete?text=%2Fh`, { headers: auth });
  const completed = await completion.json();
  assert.deepEqual(completed.items.map((item) => item.text), ['/help']);

  const argumentCompletion = await fetch(
    `${bridgeApp.baseUrl}/commands/complete?text=${encodeURIComponent('/model op')}`,
    { headers: auth }
  );
  const argumentPayload = await argumentCompletion.json();
  assert.equal(argumentPayload.replaceFrom, 7);
  assert.deepEqual(argumentPayload.items.map((item) => item.text), ['openai/gpt-5.5']);

  const response = await fetch(`${bridgeApp.baseUrl}/commands/execute`, {
    method: 'POST',
    headers: { ...auth, 'Content-Type': 'application/json' },
    body: JSON.stringify({ sessionId: 'legacy-phone-alias', command: 'debug-skill', rawText: '/debug-skill inspect' })
  });
  assert.equal(response.status, 200);
  const payload = await response.json();
  assert.equal(payload.type, 'send');
  assert.equal(payload.message, 'Use skill debug-skill: inspect');
  assert.equal(db.hermesSessionBindings.get('legacy-phone-alias').storedSessionId, payload.session?.sessionId || db.hermesSessionBindings.get('legacy-phone-alias').storedSessionId);

  const branchResponse = await fetch(`${bridgeApp.baseUrl}/commands/execute`, {
    method: 'POST',
    headers: { ...auth, 'Content-Type': 'application/json' },
    body: JSON.stringify({ sessionId: 'legacy-phone-alias', command: 'branch', rawText: '/branch Mobile path' })
  });
  assert.equal(branchResponse.status, 200);
  const branchPayload = await branchResponse.json();
  assert.equal(branchPayload.type, 'session_changed');
  assert.equal(branchPayload.session.title, 'Mobile path');
  assert.equal(branchPayload.session.parentSessionId, db.hermesSessionBindings.get('legacy-phone-alias').storedSessionId);
});

test('prompt.submit maps native events to existing SSE and run polling', async () => {
  const response = await fetch(`${bridgeApp.baseUrl}/stream?prompt=hello&sessionId=legacy-phone-alias`, { headers: auth });
  assert.equal(response.status, 200);
  const frames = await collectSseFrames(response);
  const submitted = frames.find((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.activity === 'Hermes run submitted');
  assert.ok(submitted?.payload.runId);
  assert.match(submitted.payload.remoteMessageId, /^hermes_/);
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.category === 'tool'));
  assert.ok(frames.some((frame) => frame.type === 'ACTION_FRAME' && frame.payload.approvalId === 'approval-1'));
  const assistantFrame = frames.find((frame) => (
    frame.type === 'TEXT_FRAME' && frame.payload.remoteMessageId
  ));
  assert.match(assistantFrame?.payload.remoteMessageId || '', /^hermes_/);

  const status = await fetch(`${bridgeApp.baseUrl}/runs/${encodeURIComponent(submitted.payload.runId)}`, { headers: auth });
  const run = await status.json();
  assert.equal(run.status, 'completed');
  assert.match(run.assistantMessageId, /^hermes_/);
  assert.equal(run.output, 'Hello from native Hermes');
});

test('disconnect after prompt submission reconnects without resubmitting', async () => {
  const before = rpcMock.state.promptSubmissions;
  const response = await fetch(`${bridgeApp.baseUrl}/stream?prompt=disconnect%20once&sessionId=legacy-phone-alias`, { headers: auth });
  const frames = await collectSseFrames(response);
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.activity === 'Hermes stream interrupted'));
  await new Promise((resolve) => setTimeout(resolve, 600));
  assert.equal(rpcMock.state.promptSubmissions, before + 1);
  assert.ok(rpcMock.state.connections >= 2);
});
