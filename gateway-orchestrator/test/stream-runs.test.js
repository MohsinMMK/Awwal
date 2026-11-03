import assert from 'node:assert/strict';
import { EventEmitter } from 'node:events';
import { mock, test } from 'node:test';
import { STREAM_ID_PATTERN } from '../adapters/awwalAgentContract.js';
import { StreamRunRegistry, parseLastEventId } from '../lib/streamRuns.js';

class FakeResponse extends EventEmitter {
  constructor() {
    super();
    this.chunks = [];
    this.writableEnded = false;
    this.destroyed = false;
  }

  write(chunk) {
    this.chunks.push(String(chunk));
    return true;
  }

  end() {
    this.writableEnded = true;
    this.emit('finish');
  }

  disconnect() {
    this.destroyed = true;
    this.emit('close');
  }

  get body() {
    return this.chunks.join('');
  }

  get events() {
    return this.body.split('\n\n').filter(Boolean);
  }

  get frameSeqs() {
    return this.events
      .filter((event) => event.startsWith('id: '))
      .map((event) => Number(event.split('\n')[0].split(':').pop()));
  }
}

const text = (value, extra = {}) => ({ type: 'TEXT_FRAME', timestamp: 't', payload: { text: value, ...extra } });
const thought = (state, extra = {}) => ({ type: 'THOUGHT_FRAME', timestamp: 't', payload: { state, activity: 'a', ...extra } });

const registry = (overrides = {}) => {
  const events = [];
  const reg = new StreamRunRegistry({
    retryMs: 3000,
    maxFrames: 4000,
    maxBytes: 1024 * 1024,
    totalBytes: 32 * 1024 * 1024,
    retentionMs: 300_000,
    detachGraceMs: 120_000,
    maxRuns: 200,
    heartbeatMs: 60_000,
    emit: (type, data) => events.push({ type, data }),
    hasListeners: () => true,
    ...overrides
  });
  reg.events = events;
  return reg;
};

const newRun = (reg, overrides = {}) => reg.create({
  principalId: 'device:a',
  clientRequestId: null,
  agentId: 'hermes',
  sessionId: 's1',
  ...overrides
});

test('stream ids are 16 random bytes in base64url with the str_ prefix', () => {
  const reg = registry();
  const run = newRun(reg);
  assert.match(run.streamId, STREAM_ID_PATTERN);
  assert.notEqual(newRun(reg).streamId, run.streamId);
  assert.deepEqual(parseLastEventId(`${run.streamId}:42`), { streamId: run.streamId, seq: 42 });
  assert.equal(parseLastEventId('str_short:1'), null);
  assert.equal(parseLastEventId(`${run.streamId}:1234567890`), null);
  assert.equal(parseLastEventId(`${run.streamId}:-1`), null);
});

test('seq increases by exactly one and the wire puts id before data, blank-line terminated', () => {
  const reg = registry();
  const run = newRun(reg);
  assert.equal(reg.append(run, text('a')), 1);
  assert.equal(reg.append(run, text('b')), 2);
  assert.equal(reg.append(run, text('c')), 3);
  const wire = run.frames[1].wire;
  assert.equal(wire, `id: ${run.streamId}:2\ndata: ${JSON.stringify(text('b'))}\n\n`);
});

test('attach writes retry first, then replays frames after the cursor', () => {
  const reg = registry();
  const run = newRun(reg);
  for (const value of ['a', 'b', 'c', 'd']) reg.append(run, text(value));
  const res = new FakeResponse();
  reg.attach(run, res, { afterSeq: 2 });
  assert.equal(res.chunks[0], 'retry: 3000\n\n');
  assert.deepEqual(res.frameSeqs, [3, 4]);
  reg.append(run, text('e'));
  assert.deepEqual(res.frameSeqs, [3, 4, 5]);
  reg.finish(run);
  assert.equal(res.writableEnded, true);
});

test('fan-out keeps an independent cursor per subscriber', () => {
  const reg = registry();
  const run = newRun(reg);
  const first = new FakeResponse();
  reg.attach(run, first, { afterSeq: 0 });
  reg.append(run, text('a'));
  reg.append(run, text('b'));
  const second = new FakeResponse();
  reg.attach(run, second, { afterSeq: 1 });
  reg.append(run, text('c'));
  assert.deepEqual(first.frameSeqs, [1, 2, 3]);
  assert.deepEqual(second.frameSeqs, [2, 3]);
  assert.equal(run.subscribers.size, 2);
  reg.attach(run, new FakeResponse(), { afterSeq: 3 });
  assert.equal(reg.canAttach(run), false, 'a fourth reader is refused');
});

test('frame and byte bounds drop the oldest frames and advance firstRetainedSeq', () => {
  const byFrames = registry({ maxFrames: 3 });
  const run = newRun(byFrames);
  for (let index = 0; index < 5; index += 1) byFrames.append(run, text(`f${index}`));
  assert.equal(run.frames.length, 3);
  assert.equal(run.firstRetainedSeq, 3);

  const byBytes = registry({ maxBytes: 1024 });
  const big = newRun(byBytes);
  for (let index = 0; index < 10; index += 1) byBytes.append(big, text('x'.repeat(300)));
  assert.ok(big.bytes <= 1024);
  assert.ok(big.firstRetainedSeq > 1);
  assert.equal(big.frames.at(-1).seq, 10);
  assert.equal(byBytes.bufferedBytes, big.bytes);
});

test('gap is detectable when the cursor is older than the retained window', () => {
  const reg = registry({ maxFrames: 2 });
  const run = newRun(reg);
  for (let index = 0; index < 5; index += 1) reg.append(run, text(`f${index}`));
  assert.equal(run.firstRetainedSeq, 4);
  assert.equal(1 < run.firstRetainedSeq - 1, true, 'cursor 1 is a gap');
  assert.equal(3 < run.firstRetainedSeq - 1, false, 'cursor 3 can resume');
});

test('global budget evicts the oldest terminal run first, then trims the largest live run', () => {
  const reg = registry({ totalBytes: 2000, maxBytes: 100_000 });
  const old = newRun(reg);
  reg.append(old, text('o'.repeat(500)));
  reg.finish(old);
  const newer = newRun(reg);
  reg.append(newer, text('n'.repeat(500)));
  reg.finish(newer);
  const live = newRun(reg);
  reg.append(live, text('l'.repeat(900)));
  assert.equal(reg.runs.has(old.streamId), false, 'oldest terminal run evicted first');
  assert.ok(reg.getTombstone({ principalId: 'device:a', streamId: old.streamId }));
  assert.equal(reg.runs.has(newer.streamId), true);
  reg.append(live, text('l'.repeat(900)));
  assert.equal(reg.runs.has(newer.streamId), false);
  reg.append(live, text('l'.repeat(900)));
  assert.ok(reg.bufferedBytes <= 2000);
  assert.ok(live.firstRetainedSeq > 1, 'largest live run trimmed when no terminal run is left');

  const capped = registry({ maxRuns: 2 });
  const a = newRun(capped);
  capped.finish(a);
  newRun(capped);
  newRun(capped);
  assert.equal(capped.runs.has(a.streamId), false, 'maxRuns evicts terminal runs');
});

test('detach grace appends STREAM_DETACHED, aborts the upstream, and finishes abandoned', () => {
  mock.timers.enable({ apis: ['setTimeout', 'setInterval'] });
  try {
    const reg = registry({ detachGraceMs: 120_000 });
    const run = newRun(reg);
    const res = new FakeResponse();
    reg.attach(run, res, { afterSeq: 0 });
    reg.append(run, text('a', { runId: 'rpc_1' }));
    res.disconnect();
    assert.equal(run.status, 'detached');
    mock.timers.tick(119_000);
    assert.equal(run.terminal, false);
    const back = new FakeResponse();
    reg.attach(run, back, { afterSeq: 1 });
    assert.equal(run.status, 'streaming', 're-attach cancels the timer');
    back.disconnect();
    mock.timers.tick(120_000);
    assert.equal(run.signal.aborted, true);
    assert.equal(run.outcome, 'abandoned');
    const last = JSON.parse(run.frames.at(-1).wire.split('\ndata: ')[1]);
    assert.equal(last.payload.code, 'STREAM_DETACHED');
    assert.equal(last.payload.category, 'stream');
    assert.equal(last.payload.runId, 'rpc_1');
  } finally {
    mock.timers.reset();
  }
});

test('outcome rules follow the last terminal and run-category thoughts', () => {
  const outcomeOf = (frames) => {
    const reg = registry();
    const run = newRun(reg);
    for (const frame of frames) reg.append(run, frame);
    reg.finish(run);
    return run.outcome;
  };
  assert.equal(outcomeOf([text('a'), thought('SUCCESS', { category: 'run' })]), 'completed');
  assert.equal(outcomeOf([thought('FAILED', { category: 'run' })]), 'failed');
  assert.equal(outcomeOf([thought('CANCELLED')]), 'cancelled');
  assert.equal(outcomeOf([thought('RUNNING', { category: 'run' })]), 'interrupted');
  assert.equal(outcomeOf([text('only text')]), 'completed');
  assert.equal(outcomeOf([thought('FAILED', { category: 'tool' }), thought('SUCCESS', { category: 'run' })]), 'completed');
});

test('run.finished and approval.requested are emitted with thin data', () => {
  const reg = registry();
  const run = newRun(reg);
  reg.append(run, thought('RUNNING', { runId: 'rpc_9', category: 'run' }));
  reg.append(run, { type: 'ACTION_FRAME', timestamp: 't', payload: { actionId: 'ap1', approvalId: 'ap1', status: 'PENDING', kind: 'approval_request', title: 'Approval needed', prompt: 'rm -rf' } });
  reg.append(run, thought('SUCCESS', { category: 'run' }));
  reg.finish(run);
  const approval = reg.events.find((event) => event.type === 'approval.requested');
  assert.deepEqual(approval.data, { streamId: run.streamId, runId: 'rpc_9', agentId: 'hermes', sessionId: 's1', approvalId: 'ap1', title: 'Approval needed' });
  const finished = reg.events.find((event) => event.type === 'run.finished');
  assert.equal(finished.data.outcome, 'completed');
  assert.equal(finished.data.runId, 'rpc_9');
  assert.equal(finished.data.frameCount, 3);
  assert.equal(JSON.stringify(finished.data).includes('rm -rf'), false);
  assert.equal(reg.events.filter((event) => event.type === 'stream.frame').length, 3);
});

test('expired runs become id-only tombstones that still match the clientRequestId', () => {
  mock.timers.enable({ apis: ['setTimeout'] });
  try {
    const reg = registry({ retentionMs: 1000 });
    const run = newRun(reg, { clientRequestId: 'client-req-1', requestFingerprint: 'fp' });
    reg.append(run, text('a'));
    reg.finish(run);
    assert.equal(reg.getByClientRequestId({ principalId: 'device:a', clientRequestId: 'client-req-1' }), run);
    mock.timers.tick(1000);
    assert.equal(reg.runs.size, 0);
    assert.equal(reg.bufferedBytes, 0);
    assert.equal(reg.getByClientRequestId({ principalId: 'device:a', clientRequestId: 'client-req-1' }), null);
    const tombstone = reg.getTombstoneByClientRequestId({ principalId: 'device:a', clientRequestId: 'client-req-1' });
    assert.deepEqual(Object.keys(tombstone).sort(), ['clientRequestId', 'expiredAt', 'principalId', 'requestFingerprint', 'streamId']);
    assert.equal(tombstone.requestFingerprint, 'fp');
  } finally {
    mock.timers.reset();
  }
});

test('tombstones are bounded by count and TTL', () => {
  let clock = 0;
  const reg = registry({ maxTombstones: 2, tombstoneTtlMs: 100, now: () => clock });
  const runs = [newRun(reg), newRun(reg), newRun(reg)];
  for (const run of runs) {
    reg.finish(run, { emit: false });
    reg.expire(run.streamId);
  }
  assert.equal(reg.tombstones.size, 2);
  assert.equal(reg.getTombstone({ principalId: 'device:a', streamId: runs[0].streamId }), null);
  clock = 200;
  assert.equal(reg.getTombstone({ principalId: 'device:a', streamId: runs[2].streamId }), null);
  assert.equal(reg.tombstones.size, 0);
});

test('a different principal can never see or resume a stream', () => {
  const reg = registry();
  const run = newRun(reg, { clientRequestId: 'client-req-2' });
  assert.equal(reg.get({ principalId: 'device:b', streamId: run.streamId }), null);
  assert.equal(reg.get({ principalId: 'operator', streamId: run.streamId }), null);
  assert.equal(reg.getByClientRequestId({ principalId: 'device:b', clientRequestId: 'client-req-2' }), null);
  reg.finish(run, { emit: false });
  reg.expire(run.streamId);
  assert.equal(reg.getTombstone({ principalId: 'device:b', streamId: run.streamId }), null);
});

test('request fingerprints bind agent, prompt and attachments but not the session', () => {
  const reg = registry();
  const base = reg.fingerprint({ agentId: 'hermes', prompt: 'hi', attachmentIds: ['b', 'a'] });
  assert.equal(base, reg.fingerprint({ agentId: 'hermes', prompt: 'hi', attachmentIds: ['a', 'b'] }));
  assert.notEqual(base, reg.fingerprint({ agentId: 'hermes', prompt: 'hi!', attachmentIds: ['a', 'b'] }));
  assert.notEqual(base, reg.fingerprint({ agentId: 'other', prompt: 'hi', attachmentIds: ['a', 'b'] }));
  assert.notEqual(base, new StreamRunRegistry().fingerprint({ agentId: 'hermes', prompt: 'hi', attachmentIds: ['a', 'b'] }));
});

test('closeAll aborts upstreams and ends subscribers', () => {
  const reg = registry();
  const run = newRun(reg);
  const res = new FakeResponse();
  reg.attach(run, res, { afterSeq: 0 });
  reg.closeAll();
  assert.equal(run.signal.aborted, true);
  assert.equal(res.writableEnded, true);
  assert.equal(run.outcome, 'interrupted');
});

test('attaching to a terminal run replays and ends the response', () => {
  const reg = registry();
  const run = newRun(reg);
  reg.append(run, text('a'));
  reg.append(run, text('b'));
  reg.finish(run);
  const res = new FakeResponse();
  reg.attach(run, res, { afterSeq: 0 });
  assert.deepEqual(res.frameSeqs, [1, 2]);
  assert.equal(res.writableEnded, true);
  assert.equal(reg.append(run, text('late')), null, 'appends after finish are dropped');
});
