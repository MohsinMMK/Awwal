import assert from 'node:assert/strict';
import http from 'node:http';
import crypto from 'node:crypto';
import express from 'express';
import { readFileSync } from 'node:fs';
import { after, before, test } from 'node:test';
import { WebSocketServer } from 'ws';
import { createHermesBridge } from '../adapters/hermesBridge.js';
import { HermesNativeRuntime } from '../adapters/hermesNativeRuntime.js';
import { db } from '../lib/sharedState.js';

const BRIDGE_KEY = 'native-bridge-key';
const RPC_TOKEN = 'native-rpc-secret';
const stableFixture = JSON.parse(readFileSync(
  new URL('./fixtures/hermes-tui-rpc-v2026.8.3.json', import.meta.url),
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
    interrupted: [],
    undoCalls: 0,
    undoError: null,
    undoResult: null,
    running: false,
    held: []
  };

  const response = (ws, id, result) => ws.send(JSON.stringify({ jsonrpc: '2.0', id, result }));
  const error = (ws, id, code, message) => ws.send(JSON.stringify({ jsonrpc: '2.0', id, error: { code, message } }));
  const event = (ws, type, sessionId, payload = {}) => ws.send(JSON.stringify({
    jsonrpc: '2.0',
    method: 'event',
    params: { type, session_id: sessionId, payload }
  }));

  // Mirrors Hermes methods_tools.py `undo`: soft-delete from the newest user turn
  // onward (rewind_to_message) and return {type:'prefill', message, notice}.
  const undo = (ws, id, params) => {
    state.undoCalls += 1;
    if (state.undoError) return error(ws, id, state.undoError, `mock undo error ${state.undoError}`);
    if (state.undoResult) return response(ws, id, state.undoResult);
    const stored = state.liveToStored.get(params.session_id);
    if (!stored) return error(ws, id, 4001, 'no active session to undo');
    const messages = state.sessions.get(stored).messages;
    const index = messages.map((message) => message.role).lastIndexOf('user');
    if (index < 0) return error(ws, id, 4018, 'no user messages to undo');
    const removed = messages.splice(index);
    return response(ws, id, {
      ...stableFixture.undoDispatchResult,
      message: removed[0].text,
      notice: `↶ Undid 1 turn (${removed.length} message(s)). Edit and resubmit, or send a new message.`
    });
  };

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
        response(ws, request.id, { session_id: params.session_id, session_key: stored, running: state.running });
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
        // Hermes routes _PENDING_INPUT_COMMANDS (including undo) to command.dispatch.
        if (params.command.split(/\s+/)[0] === 'undo') return undo(ws, request.id, params);
        if (params.command.startsWith('debug-skill')) {
          error(ws, request.id, 4018, 'skill command: use command.dispatch for /debug-skill');
        } else {
          response(ws, request.id, { output: `native output: /${params.command}` });
        }
        return;
      }
      if (request.method === 'command.dispatch') {
        if (params.name === 'undo') return undo(ws, request.id, params);
        response(ws, request.id, {
          ...stableFixture.skillDispatchResult,
          name: params.name,
          message: `Use skill ${params.name}: ${params.arg}`
        });
        return;
      }
      if (request.method === 'prompt.submit') {
        state.promptSubmissions += 1;
        if (params.text === 'reject me') return error(ws, request.id, 4009, 'session busy');
        const stored = state.liveToStored.get(params.session_id);
        const session = state.sessions.get(stored);
        session.messages.push({ role: 'user', text: params.text });
        response(ws, request.id, stableFixture.promptSubmitResult);
        if (params.text === 'disconnect once') {
          setImmediate(() => ws.close());
          return;
        }
        if (params.text === 'spaced chunks') {
          setImmediate(() => {
            for (const text of ['Hello', ' ', 'world', '\n\n', 'Next']) {
              event(ws, 'message.delta', params.session_id, { text });
            }
            event(ws, 'message.complete', params.session_id, { text: 'Hello world\n\nNext' });
          });
          return;
        }
        if (params.text === 'hold open') {
          // The run stays non-terminal until the test calls state.held[n].finish().
          state.held.push({
            finish: () => {
              session.messages.push({ role: 'assistant', text: 'Held reply' });
              event(ws, 'message.complete', params.session_id, { text: 'Held reply' });
            }
          });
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

test('a rejected prompt does not capture the next prompt of the session', async () => {
  const url = `${bridgeApp.baseUrl}/stream?sessionId=rejected-prompt-alias&prompt=`;
  await (await fetch(`${url}reject%20me`, { headers: auth })).text();
  const frames = await collectSseFrames(await fetch(`${url}hello`, { headers: auth, signal: AbortSignal.timeout(3_000) }));
  assert.ok(frames.some((frame) => frame.type === 'TEXT_FRAME'), 'the second prompt receives its own reply');
});

test('whitespace-only deltas survive streaming', async () => {
  const response = await fetch(`${bridgeApp.baseUrl}/stream?prompt=spaced%20chunks&sessionId=spaced-alias`, { headers: auth });
  const text = (await collectSseFrames(response))
    .filter((frame) => frame.type === 'TEXT_FRAME')
    .map((frame) => frame.payload.text)
    .join('');
  assert.ok(text.startsWith('Hello world\n\nNext'), JSON.stringify(text));
});

test('a poll while Hermes is still running does not finish the run with an interim message', async () => {
  const response = await fetch(`${bridgeApp.baseUrl}/stream?prompt=hold%20open&sessionId=interim-alias`, { headers: auth });
  const decoder = new TextDecoder();
  let received = '';
  let runId = '';
  const reader = response.body.getReader();
  while (!runId) {
    const { value, done } = await reader.read();
    assert.equal(done, false, 'the stream stays open while the run is held');
    received += decoder.decode(value, { stream: true });
    runId = /Hermes run submitted/.test(received) ? /"runId":"([^"]+)"/.exec(received)?.[1] || '' : '';
  }
  const poll = async () => (await fetch(`${bridgeApp.baseUrl}/runs/${encodeURIComponent(runId)}`, { headers: auth })).json();
  [...rpcMock.state.sessions.values()].at(-1).messages.push({ role: 'assistant', text: 'Let me check' });
  rpcMock.state.running = true;
  try {
    assert.equal((await poll()).terminal, false);
  } finally {
    rpcMock.state.running = false;
  }
  rpcMock.state.held.pop().finish();
  while (!(await reader.read()).done) { /* drain until the run settles the stream */ }
  assert.equal((await poll()).output, 'Held reply');
});

// --- T3-F2: Hermes-native rewind (edit last message / regenerate) ---------------------

const jsonHeaders = { ...auth, 'Content-Type': 'application/json' };
const newRequestId = () => `rw_${crypto.randomUUID()}`;

const seededSession = async (title, messages) => {
  const response = await fetch(`${bridgeApp.baseUrl}/sessions`, {
    method: 'POST',
    headers: jsonHeaders,
    body: JSON.stringify({ title })
  });
  const sessionId = (await response.json()).session.sessionId;
  rpcMock.state.sessions.get(sessionId).messages.push(...messages.map((message) => ({ ...message })));
  return sessionId;
};

const lastUserMessageId = async (sessionId) => {
  const response = await fetch(`${bridgeApp.baseUrl}/sessions/${sessionId}/messages?offset=0&limit=200`, { headers: auth });
  return (await response.json()).messages.filter((message) => message.role === 'user').at(-1)?.id;
};

const rewind = (sessionId, body) => fetch(`${bridgeApp.baseUrl}/sessions/${encodeURIComponent(sessionId)}/rewind`, {
  method: 'POST',
  headers: jsonHeaders,
  body: JSON.stringify(body)
});

const captureConsole = async (task) => {
  const lines = [];
  const originals = {};
  for (const level of ['log', 'info', 'warn', 'error']) {
    originals[level] = console[level];
    console[level] = (...args) => { lines.push(args.map(String).join(' ')); };
  }
  try {
    return { result: await task(), lines };
  } finally {
    Object.assign(console, originals);
  }
};

const twoTurns = (secondPrompt = 'second prompt text') => [
  { role: 'user', text: 'first prompt text' },
  { role: 'assistant', text: 'first reply text' },
  { role: 'user', text: secondPrompt },
  { role: 'assistant', text: 'second reply text' }
];

test('rewind removes the last exchange through one command.dispatch undo and never logs text', async () => {
  const sessionId = await seededSession('Rewind success', twoTurns('private second prompt'));
  const expected = await lastUserMessageId(sessionId);
  assert.match(expected, /^hermes_/);
  const before = rpcMock.state.undoCalls;
  const clientRequestId = newRequestId();

  const { result: response, lines } = await captureConsole(() => rewind(sessionId, {
    turns: 1,
    expectedLastUserMessageId: expected,
    clientRequestId
  }));
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.deepEqual(body, {
    success: true,
    sessionId,
    rewoundTurns: 1,
    prefill: 'private second prompt',
    notice: '↶ Undid 1 turn (2 message(s)). Edit and resubmit, or send a new message.'
  });
  assert.equal(rpcMock.state.undoCalls, before + 1);
  assert.deepEqual(rpcMock.state.sessions.get(sessionId).messages.map((message) => message.text), [
    'first prompt text',
    'first reply text'
  ]);
  const logged = lines.join('\n');
  assert.equal(logged.includes('private second prompt'), false);
  assert.equal(logged.includes('second reply text'), false);
  assert.match(logged, /rewind code=REWOUND status=200/);

  // Same idempotency key again (for example a retry on a second gateway URL): the
  // cached body is replayed and Hermes is not asked to undo a second turn.
  const replay = await rewind(sessionId, { turns: 1, expectedLastUserMessageId: expected, clientRequestId });
  assert.equal(replay.status, 200);
  assert.deepEqual(await replay.json(), body);
  assert.equal(rpcMock.state.undoCalls, before + 1);
  assert.equal(rpcMock.state.sessions.get(sessionId).messages.length, 2);
});

test('concurrent rewinds are serialized per session and never remove two turns', async () => {
  const sessionId = await seededSession('Rewind race', twoTurns());
  const expected = await lastUserMessageId(sessionId);
  const before = rpcMock.state.undoCalls;
  // `turns` omitted: kotlinx.serialization drops default values, so 1 is implied.
  const responses = await Promise.all([
    rewind(sessionId, { expectedLastUserMessageId: expected, clientRequestId: newRequestId() }),
    rewind(sessionId, { expectedLastUserMessageId: expected, clientRequestId: newRequestId() })
  ]);
  const statuses = responses.map((response) => response.status).sort();
  assert.deepEqual(statuses, [200, 409]);
  const conflict = await responses.find((response) => response.status === 409).json();
  assert.equal(conflict.code, 'TRANSCRIPT_DIVERGED');
  assert.equal(conflict.success, false);
  assert.equal(rpcMock.state.undoCalls, before + 1);
  assert.equal(rpcMock.state.sessions.get(sessionId).messages.length, 2);

  const duplicateSession = await seededSession('Rewind duplicate', twoTurns());
  const duplicateExpected = await lastUserMessageId(duplicateSession);
  const sharedKey = newRequestId();
  const duplicates = await Promise.all([1, 2].map(() => rewind(duplicateSession, {
    turns: 1,
    expectedLastUserMessageId: duplicateExpected,
    clientRequestId: sharedKey
  })));
  assert.deepEqual(duplicates.map((response) => response.status), [200, 200]);
  const [first, second] = await Promise.all(duplicates.map((response) => response.json()));
  assert.deepEqual(first, second);
  assert.equal(rpcMock.state.undoCalls, before + 2);
  assert.equal(rpcMock.state.sessions.get(duplicateSession).messages.length, 2);
});

test('rewind precondition rejects a diverged transcript or an empty one without dispatching', async () => {
  const sessionId = await seededSession('Rewind diverged', twoTurns());
  const before = rpcMock.state.undoCalls;
  const diverged = await rewind(sessionId, {
    turns: 1,
    expectedLastUserMessageId: 'hermes_not_the_last_user_message',
    clientRequestId: newRequestId()
  });
  assert.equal(diverged.status, 409);
  assert.equal((await diverged.json()).code, 'TRANSCRIPT_DIVERGED');

  const emptySession = await seededSession('Rewind empty', []);
  const empty = await rewind(emptySession, {
    turns: 1,
    expectedLastUserMessageId: 'hermes_anything',
    clientRequestId: newRequestId()
  });
  assert.equal(empty.status, 409);
  assert.equal((await empty.json()).code, 'NOTHING_TO_UNDO');
  assert.equal(rpcMock.state.undoCalls, before);
  assert.equal(rpcMock.state.sessions.get(sessionId).messages.length, 4);

  const missing = await rewind('stored-does-not-exist', {
    turns: 1,
    expectedLastUserMessageId: 'hermes_anything',
    clientRequestId: newRequestId()
  });
  assert.equal(missing.status, 404);
  assert.equal((await missing.json()).code, 'SESSION_NOT_FOUND');
});

test('rewind answers 409 SESSION_BUSY while the gateway has a non-terminal run for the session', async () => {
  const sessionId = await seededSession('Rewind busy', twoTurns());
  const expected = await lastUserMessageId(sessionId);
  const heldBefore = rpcMock.state.held.length;
  const stream = await fetch(`${bridgeApp.baseUrl}/stream?prompt=${encodeURIComponent('hold open')}&sessionId=${sessionId}`, { headers: auth });
  assert.equal(stream.status, 200);
  const deadline = Date.now() + 2_000;
  while (rpcMock.state.held.length === heldBefore && Date.now() < deadline) {
    await new Promise((resolve) => setTimeout(resolve, 10));
  }
  assert.equal(rpcMock.state.held.length, heldBefore + 1);

  const before = rpcMock.state.undoCalls;
  const busy = await rewind(sessionId, { turns: 1, expectedLastUserMessageId: expected, clientRequestId: newRequestId() });
  assert.equal(busy.status, 409);
  assert.equal((await busy.json()).code, 'SESSION_BUSY');
  assert.equal(rpcMock.state.undoCalls, before);

  rpcMock.state.held.at(-1).finish();
  const frames = await collectSseFrames(stream);
  assert.ok(frames.some((frame) => frame.type === 'THOUGHT_FRAME' && frame.payload.state === 'SUCCESS'));
});

test('Hermes undo errors map to the phone contract codes', async () => {
  const cases = [
    { hermes: 4009, status: 409, code: 'SESSION_BUSY' },
    { hermes: 4018, status: 409, code: 'NOTHING_TO_UNDO' },
    { hermes: 5008, status: 503, code: 'HISTORY_UNAVAILABLE' },
    { hermes: 4001, status: 404, code: 'SESSION_NOT_FOUND' },
    { hermes: 4004, status: 502, code: 'REWIND_FAILED' }
  ];
  const sessionId = await seededSession('Rewind errors', twoTurns());
  const expected = await lastUserMessageId(sessionId);
  try {
    for (const item of cases) {
      rpcMock.state.undoError = item.hermes;
      const response = await rewind(sessionId, { turns: 1, expectedLastUserMessageId: expected, clientRequestId: newRequestId() });
      assert.equal(response.status, item.status, `Hermes ${item.hermes}`);
      const body = await response.json();
      assert.equal(body.code, item.code, `Hermes ${item.hermes}`);
      assert.equal(body.success, false);
      assert.equal(String(body.error).includes('mock undo error'), false, 'Hermes error text is not exposed');
      if (item.status === 503) {
        assert.equal(response.headers.get('retry-after'), '15');
        assert.equal(body.retryAfterSeconds, 15);
      }
    }
    rpcMock.state.undoError = null;
    rpcMock.state.undoResult = { type: 'send', message: 'unexpected' };
    const unexpected = await rewind(sessionId, { turns: 1, expectedLastUserMessageId: expected, clientRequestId: newRequestId() });
    assert.equal(unexpected.status, 502);
    const unexpectedBody = await unexpected.json();
    assert.equal(unexpectedBody.code, 'REWIND_FAILED');
    assert.equal(unexpectedBody.error, 'Hermes returned an unexpected undo result');
  } finally {
    rpcMock.state.undoError = null;
    rpcMock.state.undoResult = null;
  }
  assert.equal(rpcMock.state.sessions.get(sessionId).messages.length, 4);
});

test('rewind validates turns, the precondition id and the idempotency key', async () => {
  const sessionId = await seededSession('Rewind validation', twoTurns());
  const expected = await lastUserMessageId(sessionId);
  const before = rpcMock.state.undoCalls;
  const invalid = [
    [{ turns: 2, expectedLastUserMessageId: expected, clientRequestId: newRequestId() }, 'INVALID_TURNS'],
    [{ turns: '1', expectedLastUserMessageId: expected, clientRequestId: newRequestId() }, 'INVALID_TURNS'],
    [{ turns: 1, expectedLastUserMessageId: expected, clientRequestId: 'short' }, 'INVALID_REQUEST'],
    [{ turns: 1, expectedLastUserMessageId: expected, clientRequestId: 'rw_has spaces_in_it' }, 'INVALID_REQUEST'],
    [{ turns: 1, expectedLastUserMessageId: expected }, 'INVALID_REQUEST'],
    [{ turns: 1, expectedLastUserMessageId: '', clientRequestId: newRequestId() }, 'INVALID_REQUEST'],
    [{ turns: 1, expectedLastUserMessageId: 'x'.repeat(201), clientRequestId: newRequestId() }, 'INVALID_REQUEST']
  ];
  for (const [body, code] of invalid) {
    const response = await rewind(sessionId, body);
    assert.equal(response.status, 400, JSON.stringify(body).slice(0, 80));
    assert.equal((await response.json()).code, code);
  }
  assert.equal(rpcMock.state.undoCalls, before);
});

test('typed /undo is a dangerous command whose prefill result fills the composer instead of sending', async () => {
  const catalog = await (await fetch(`${bridgeApp.baseUrl}/commands`, { headers: auth })).json();
  assert.equal(catalog.commands.find((command) => command.name === 'undo').risk, 'dangerous');

  const sessionId = await seededSession('Typed undo', twoTurns('typed undo prompt'));
  const response = await fetch(`${bridgeApp.baseUrl}/commands/execute`, {
    method: 'POST',
    headers: jsonHeaders,
    body: JSON.stringify({ sessionId, command: 'undo', rawText: '/undo' })
  });
  assert.equal(response.status, 200);
  const payload = await response.json();
  assert.equal(payload.type, 'prefill');
  assert.equal(payload.prompt, 'typed undo prompt');
  assert.equal(payload.message, 'typed undo prompt');
  assert.match(payload.text, /^↶ Undid 1 turn \(2 message\(s\)\)/);
  assert.equal(rpcMock.state.sessions.get(sessionId).messages.length, 2);
});

test('the native manifest advertises runtimeCapabilities.rewind', async () => {
  const manifest = await (await fetch(`${bridgeApp.baseUrl}/manifest`, { headers: auth })).json();
  assert.equal(manifest.runtimeCapabilities.rewind, true);
});

test('commandResult keeps prefill separate from send and skill', () => {
  const runtime = new HermesNativeRuntime({ rpc: { on() {} }, bindings: new Map() });
  assert.deepEqual(runtime.commandResult({ type: 'prefill', message: 'draft', notice: 'Undid' }, 'undo'), {
    success: true, type: 'prefill', prompt: 'draft', message: 'draft', text: 'Undid'
  });
  assert.equal(
    runtime.commandResult({ type: 'prefill', message: 'draft' }, 'undo').text,
    'Hermes moved your last message back to the composer.'
  );
  assert.equal(runtime.commandResult({ type: 'send', message: 'goal' }, 'goal').type, 'send');
  assert.equal(runtime.commandResult({ type: 'skill', message: 'skill' }, 'debug-skill').type, 'send');
});

test('the rewind idempotency cache is bounded to 200 entries and 10 minutes', () => {
  let now = 1_000_000;
  const runtime = new HermesNativeRuntime({ rpc: { on() {} }, bindings: new Map(), now: () => now });
  for (let index = 0; index < 201; index += 1) {
    runtime.rememberRewindResult(`s\0rw_key_${index}`, { success: true, prefill: '' });
  }
  assert.equal(runtime.rewindResults.size, 200);
  assert.equal(runtime.cachedRewindResult('s\0rw_key_0'), null);
  assert.ok(runtime.cachedRewindResult('s\0rw_key_200'));
  now += 10 * 60 * 1000;
  assert.equal(runtime.cachedRewindResult('s\0rw_key_200'), null);
  assert.equal(runtime.rewindResults.size, 0);
});
