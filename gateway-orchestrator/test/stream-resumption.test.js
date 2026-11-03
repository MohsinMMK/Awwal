import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import crypto from 'node:crypto';
import { after, before, test } from 'node:test';

const PORT = 3331;
const BASE_URL = `http://127.0.0.1:${PORT}`;
const API_KEY = 'stream-resumption-test-key';
const STREAM_ID = /^str_[A-Za-z0-9_-]{22}$/;
let server;

const waitForServer = async () => {
  const deadline = Date.now() + 8000;
  while (Date.now() < deadline) {
    try {
      const response = await fetch(`${BASE_URL}/healthz`);
      if (response.ok) return;
    } catch (_) {
      // Retry until the spawned gateway is listening.
    }
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  throw new Error('Stream-resumption test gateway did not start in time.');
};

before(async () => {
  server = spawn(process.execPath, ['server.js'], {
    cwd: new URL('..', import.meta.url),
    env: {
      ...process.env,
      PORT: String(PORT),
      NODE_ENV: 'development',
      ENABLE_MOCK_AGENTS: 'true',
      ENABLE_DEV_SEED: 'true',
      GATEWAY_API_KEY: API_KEY,
      AWWAL_GATEWAY_DATA_FILE: `/tmp/awwal-stream-resumption-${process.pid}.json`,
      AWWAL_STREAM_RETRY_MS: '3000',
      AWWAL_GATEWAY_PLUGINS: 'secret-redaction,run-metrics'
    },
    stdio: ['ignore', 'pipe', 'pipe']
  });
  await waitForServer();
});

after(async () => {
  if (!server) return;
  const stopped = new Promise((resolve) => server.once('exit', resolve));
  server.kill();
  await stopped;
});

const operator = { Authorization: `Bearer ${API_KEY}` };

/** Parses raw SSE text into events (`{ id, data, retry }`) separated by blank lines. */
const parseEvents = (text) => text.split('\n\n').filter(Boolean).map((block) => {
  const event = { comment: false };
  for (const line of block.split('\n')) {
    if (line.startsWith(':')) event.comment = true;
    else if (line.startsWith('id: ')) event.id = line.slice(4);
    else if (line.startsWith('data: ')) event.data = JSON.parse(line.slice(6));
    else if (line.startsWith('retry: ')) event.retry = Number(line.slice(7));
  }
  return event;
});

/** Reads an SSE response; stops (and aborts) after `maxFrames` data events if given. */
const readStream = async (response, { maxFrames = Infinity, controller } = {}) => {
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let raw = '';
  let frames = [];
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      raw += decoder.decode(value, { stream: true });
      const complete = raw.slice(0, raw.lastIndexOf('\n\n') + 2);
      frames = parseEvents(complete).filter((event) => event.data);
      if (frames.length >= maxFrames) {
        controller?.abort();
        break;
      }
    }
  } catch (error) {
    if (error?.name !== 'AbortError') throw error;
  }
  const complete = raw.slice(0, raw.lastIndexOf('\n\n') + 2);
  const events = parseEvents(complete);
  return { raw: complete, events, frames: events.filter((event) => event.data).slice(0, maxFrames) };
};

const seqOf = (frame) => Number(frame.id.split(':').pop());
const textOf = (frames) => frames.filter((frame) => frame.data.type === 'TEXT_FRAME').map((frame) => frame.data.payload.text).join('');

const postStream = (body, { headers = {}, signal } = {}) => fetch(`${BASE_URL}/api/chat/stream`, {
  method: 'POST',
  headers: { ...operator, 'Content-Type': 'application/json', Accept: 'text/event-stream', ...headers },
  body: JSON.stringify(body),
  signal
});

const mockStats = async () => (await (await fetch(`${BASE_URL}/api/mock-agents/hermes/_stats`)).json()).streamRequests;

const mintDevice = async () => {
  const codeResponse = await fetch(`${BASE_URL}/api/setup/local-codes`, {
    method: 'POST',
    headers: { ...operator, 'Content-Type': 'application/json' },
    body: JSON.stringify({ label: 'test phone' })
  });
  assert.equal(codeResponse.status, 201);
  const { code } = await codeResponse.json();
  const exchanged = await fetch(`${BASE_URL}/api/setup/local-exchange`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ code, deviceId: crypto.randomUUID() })
  });
  assert.equal(exchanged.status, 201);
  return (await exchanged.json()).deviceToken;
};

let resumed = null;

test('a dropped stream resumes with exactly the missed frames and no second submission', async () => {
  const body = { prompt: 'please slow stream now', agentId: 'hermes', sessionId: 'resume-1', clientRequestId: crypto.randomUUID() };
  const before = await mockStats();

  const controller = new AbortController();
  const first = await postStream(body, { signal: controller.signal });
  assert.equal(first.status, 200);
  const streamId = first.headers.get('awwal-stream-id');
  assert.match(streamId, STREAM_ID);
  const partial = await readStream(first, { maxFrames: 2, controller });
  assert.equal(partial.frames.length, 2);
  assert.equal(partial.events[0].retry, 3000, 'retry: is the first event');
  assert.deepEqual(partial.frames.map(seqOf), [1, 2]);
  const lastId = partial.frames.at(-1).id;
  assert.equal(lastId, `${streamId}:2`);

  const second = await postStream(body, { headers: { 'Last-Event-ID': lastId } });
  assert.equal(second.status, 200);
  assert.equal(second.headers.get('awwal-stream-id'), streamId);
  const rest = await readStream(second);
  assert.equal(rest.events[0].retry, 3000);
  const seqs = rest.frames.map(seqOf);
  assert.ok(seqs.every((seq) => seq >= 3), `resume replays only seq >= 3, got ${seqs}`);
  assert.deepEqual(seqs, seqs.map((_, index) => index + 3), 'no gaps and no duplicates');
  const all = [...partial.frames, ...rest.frames];
  assert.equal(textOf(all), 'chunk-1 chunk-2 chunk-3 chunk-4 chunk-5 chunk-6 ');
  assert.equal(rest.frames.at(-1).data.payload.state, 'SUCCESS');

  const uninterrupted = await readStream(await postStream({ ...body, clientRequestId: crypto.randomUUID() }));
  assert.equal(textOf(uninterrupted.frames), textOf(all));
  assert.equal(await mockStats(), before + 2, 'one upstream request per user send');
  resumed = { body, streamId, lastId: rest.frames.at(-1).id, frameCount: all.length };
});

test('reconnecting after the stream ended answers 204 complete', async () => {
  assert.ok(resumed, 'depends on the resume test');
  const response = await postStream(resumed.body, { headers: { 'Last-Event-ID': resumed.lastId } });
  assert.equal(response.status, 204);
  assert.equal(response.headers.get('awwal-resume-status'), 'complete');
  assert.equal(await response.text(), '');
});

test('retrying the same clientRequestId without Last-Event-ID replays from seq 1 without resubmitting', async () => {
  assert.ok(resumed, 'depends on the resume test');
  const before = await mockStats();
  const response = await postStream(resumed.body);
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('awwal-stream-id'), resumed.streamId);
  const replay = await readStream(response);
  assert.equal(replay.frames.length, resumed.frameCount);
  assert.equal(seqOf(replay.frames[0]), 1);
  assert.equal(await mockStats(), before, 'mock agent saw no new request');

  const otherSession = await postStream({ ...resumed.body, sessionId: 'rebound-canonical-session' });
  assert.equal(otherSession.status, 200, 'sessionId is excluded from the fingerprint');
  assert.equal(otherSession.headers.get('awwal-stream-id'), resumed.streamId);
  await otherSession.body.cancel();
  assert.equal(await mockStats(), before);
});

test('reusing a clientRequestId for a different message answers 422 and never submits', async () => {
  assert.ok(resumed, 'depends on the resume test');
  const before = await mockStats();
  const conflict = await postStream({ ...resumed.body, prompt: 'an edited message' });
  assert.equal(conflict.status, 422);
  const body = await conflict.json();
  assert.equal(body.code, 'CLIENT_REQUEST_ID_CONFLICT');
  assert.equal(body.success, false);
  assert.equal(body.error, 'This request id was already used for a different message.');
  assert.ok(body.requestId);

  const withHeader = await postStream({ ...resumed.body, prompt: 'an edited message' }, {
    headers: { 'Last-Event-ID': `${resumed.streamId}:1` }
  });
  assert.equal(withHeader.status, 422);
  await withHeader.body.cancel();
  assert.equal(await mockStats(), before);
});

test('invalid, unknown and foreign Last-Event-ID values are rejected without leaking existence', async () => {
  const invalid = await postStream({ prompt: 'hi' }, { headers: { 'Last-Event-ID': 'not-an-id' } });
  assert.equal(invalid.status, 400);
  assert.equal((await invalid.json()).code, 'LAST_EVENT_ID_INVALID');

  const unknownId = `str_${crypto.randomBytes(16).toString('base64url')}:3`;
  const unknown = await postStream({ prompt: 'hi' }, { headers: { 'Last-Event-ID': unknownId } });
  assert.equal(unknown.status, 204);
  assert.equal(unknown.headers.get('awwal-resume-status'), 'unknown');

  const badRequestId = await postStream({ prompt: 'hi', clientRequestId: 'short' });
  assert.equal(badRequestId.status, 400);
  assert.equal((await badRequestId.json()).code, 'CLIENT_REQUEST_ID_INVALID');

  const deviceA = await mintDevice();
  const deviceB = await mintDevice();
  const own = await postStream({ prompt: 'hi', agentId: 'hermes', clientRequestId: crypto.randomUUID() }, {
    headers: { Authorization: `Bearer ${deviceA}` }
  });
  assert.equal(own.status, 200);
  const ownStream = await readStream(own);
  const foreign = await postStream({ prompt: 'hi' }, {
    headers: { Authorization: `Bearer ${deviceB}`, 'Last-Event-ID': ownStream.frames[0].id }
  });
  assert.equal(foreign.status, 204);
  assert.equal(foreign.headers.get('awwal-resume-status'), 'unknown');

  const status = await fetch(`${BASE_URL}/api/chat/streams/${own.headers.get('awwal-stream-id')}`, {
    headers: { Authorization: `Bearer ${deviceB}` }
  });
  assert.equal(status.status, 404);
  const ownStatus = await fetch(`${BASE_URL}/api/chat/streams/${own.headers.get('awwal-stream-id')}`, {
    headers: { Authorization: `Bearer ${deviceA}` }
  });
  assert.equal(ownStatus.status, 200);
});

test('stream headers, retry line, CORS exposure and id-before-data framing', async () => {
  const origin = `http://localhost:${PORT}`;
  const response = await fetch(`${BASE_URL}/api/chat/stream?prompt=itinerary&agentId=hermes&clientRequestId=${crypto.randomUUID()}`, {
    headers: { ...operator, Origin: origin }
  });
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('content-type'), 'text/event-stream');
  assert.equal(response.headers.get('cache-control'), 'no-cache');
  assert.equal(response.headers.get('x-accel-buffering'), 'no');
  assert.match(response.headers.get('awwal-stream-id'), STREAM_ID);
  assert.ok(response.headers.get('x-request-id'));
  assert.match(response.headers.get('ratelimit'), /"chat-stream"; r=\d+; t=\d+/);
  assert.match(response.headers.get('ratelimit-policy'), /"chat-stream"; q=60; w=60/);
  const exposed = String(response.headers.get('access-control-expose-headers')).split(',').map((item) => item.trim());
  for (const header of ['Retry-After', 'RateLimit', 'RateLimit-Policy', 'X-Request-Id', 'Awwal-Stream-Id', 'Awwal-Resume-Status']) {
    assert.ok(exposed.includes(header), `${header} exposed`);
  }
  const { raw, frames } = await readStream(response);
  assert.ok(raw.startsWith('retry: 3000\n\n'));
  const lines = raw.split('\n');
  lines.forEach((line, index) => {
    if (line.startsWith('data: ')) assert.match(lines[index - 1], /^id: str_[A-Za-z0-9_-]{22}:\d+$/);
  });
  assert.ok(frames.some((frame) => frame.data.type === 'UI_FRAME'));
});

test('GET /api/chat/streams/:streamId reports the run', async () => {
  const response = await postStream({ prompt: 'hi', agentId: 'hermes', sessionId: 'inspect', clientRequestId: crypto.randomUUID() });
  const streamId = response.headers.get('awwal-stream-id');
  const { frames } = await readStream(response);
  const inspected = await fetch(`${BASE_URL}/api/chat/streams/${streamId}`, { headers: operator });
  assert.equal(inspected.status, 200);
  assert.equal(inspected.headers.get('cache-control'), 'no-store');
  const body = await inspected.json();
  assert.deepEqual(Object.keys(body).sort(), [
    'agentId', 'clientRequestId', 'createdAt', 'expiresAt', 'finishedAt', 'firstRetainedEventId', 'lastEventId',
    'outcome', 'runId', 'sessionId', 'status', 'streamId', 'subscribers', 'terminal', 'updatedAt'
  ]);
  assert.equal(body.streamId, streamId);
  assert.equal(body.terminal, true);
  assert.equal(body.status, 'completed');
  assert.equal(body.outcome, 'completed');
  assert.equal(body.lastEventId, frames.at(-1).id);
  assert.equal(body.firstRetainedEventId, `${streamId}:1`);
  assert.equal(body.sessionId, 'inspect');
  assert.equal(body.subscribers, 0);
  assert.ok(Date.parse(body.expiresAt) > Date.parse(body.finishedAt));

  const missing = await fetch(`${BASE_URL}/api/chat/streams/str_${'A'.repeat(22)}`, { headers: operator });
  assert.equal(missing.status, 404);
});

test('a missing agent still produces numbered frames and a failed run that can be replayed', async () => {
  const body = { prompt: 'hi', agentId: 'not-connected', clientRequestId: crypto.randomUUID() };
  const response = await postStream(body);
  const { frames } = await readStream(response);
  assert.equal(frames[0].data.payload.state, 'FAILED');
  assert.deepEqual(frames.map(seqOf), [1, 2]);
  const inspected = await (await fetch(`${BASE_URL}/api/chat/streams/${response.headers.get('awwal-stream-id')}`, { headers: operator })).json();
  assert.equal(inspected.outcome, 'failed');
  const resumedFailure = await postStream(body, { headers: { 'Last-Event-ID': frames[0].id } });
  const rest = await readStream(resumedFailure);
  assert.deepEqual(rest.frames.map(seqOf), [2]);
});

test('the secret-redaction plugin redacts the prompt before it reaches the agent and adds a notice', async () => {
  const token = `ghp_${'a1B2'.repeat(9)}`;
  const response = await postStream({ prompt: `deploy with ${token} please`, agentId: 'hermes', clientRequestId: crypto.randomUUID() });
  assert.equal(response.status, 200);
  const { raw, frames } = await readStream(response);
  assert.equal(raw.includes(token), false, 'the token never appears in the stream');
  const notice = frames.find((frame) => frame.data.payload.category === 'plugin');
  assert.ok(notice, 'plugin notice frame present');
  assert.equal(notice.data.type, 'THOUGHT_FRAME');
  assert.equal(notice.data.payload.state, 'RUNNING');
  assert.equal(notice.data.payload.activity, 'Secrets removed before sending');
  assert.equal(notice.data.payload.plugin, 'secret-redaction');
  assert.equal(notice.data.payload.thought, 'Awwal removed 1 credential-like value(s) before sending this message to Hermes.');
  assert.ok(seqOf(notice) < seqOf(frames.find((frame) => frame.data.type === 'TEXT_FRAME')), 'notice precedes the agent output');
  const echoed = textOf(frames);
  assert.match(echoed, /deploy with \[redacted:github_token\] please/);
  const stats = await (await fetch(`${BASE_URL}/api/mock-agents/hermes/_stats`)).json();
  assert.equal(stats.lastPrompt, 'deploy with [redacted:github_token] please');
});

test('the secret-redaction plugin also covers slash-command text', async () => {
  const token = `AKIA${'Q'.repeat(16)}`;
  const response = await fetch(`${BASE_URL}/api/agents/hermes/commands/execute`, {
    method: 'POST',
    headers: { ...operator, 'Content-Type': 'application/json' },
    body: JSON.stringify({ command: 'summarize', rawText: `/summarize keys ${token}`, sessionId: 'default' })
  });
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(JSON.stringify(body).includes(token), false);
  assert.match(body.prompt, /\[redacted:aws_access_key_id\]/);
});

test('system status lists both enabled plugins with metrics after redaction', async () => {
  const response = await fetch(`${BASE_URL}/api/system/status`, { headers: operator });
  assert.equal(response.status, 200);
  const { plugins, streams } = await response.json();
  assert.deepEqual(plugins.map((plugin) => plugin.name), ['secret-redaction', 'run-metrics']);
  const redaction = plugins[0];
  assert.deepEqual(redaction.hooks, ['beforeAgentRequest']);
  assert.ok(redaction.metrics.redactedMessages >= 2, 'chat and command redactions counted');
  assert.ok(redaction.metrics.byKind.github_token >= 1);
  assert.ok(redaction.stats.invocations >= 2);
  const metrics = plugins[1];
  assert.deepEqual(metrics.hooks, ['onStreamFrame', 'onRunCompleted']);
  assert.ok(metrics.metrics.runs.completed >= 1);
  assert.ok(metrics.metrics.windowSize >= 1);
  assert.ok(Number.isFinite(metrics.metrics.durationMs.p50));
  assert.ok(streams.retained >= 1);
  assert.equal(streams.limits.retryMs, 3000);
});
