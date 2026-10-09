import assert from 'node:assert/strict';
import { EventEmitter } from 'node:events';
import test from 'node:test';
import { HermesNativeRuntime } from '../adapters/hermesNativeRuntime.js';

test('closing a Hermes subscriber settles its stream while keeping the run recoverable', async () => {
  const rpc = new EventEmitter();
  rpc.request = async () => ({});
  const runtime = new HermesNativeRuntime({ rpc, bindings: new Map() });
  runtime.ensureBinding = async () => ({ storedSessionId: 'stored', liveSessionId: 'live' });
  const res = new EventEmitter();
  res.end = () => { res.writableEnded = true; };
  const stream = runtime.streamPrompt({ prompt: 'hello', sessionId: 'stored', emit: { thought() {} }, res });
  await new Promise((resolve) => setImmediate(resolve));
  res.destroyed = true;
  res.emit('close');
  assert.equal(await stream, true);
  assert.equal(runtime.runs.size, 1);
  assert.equal([...runtime.runs.values()][0].subscribers.size, 0);
  assert.equal([...runtime.runs.values()][0].terminal, false);
  assert.equal(res.listenerCount('close'), 0);
});

test('Hermes retention bounds completed runs and preserves active recovery', () => {
  const rpc = new EventEmitter();
  const now = 1_000_000_000;
  const runtime = new HermesNativeRuntime({ rpc, bindings: new Map(), now: () => now });
  runtime.runs.set('active', { runId: 'active', terminal: false, updatedAt: new Date(0).toISOString() });
  for (let index = 0; index < 200; index += 1) {
    const run = { runId: String(index), terminal: true, updatedAt: new Date(now - index).toISOString(), subscribers: new Set(), baselineMessages: ['large-history'], prompt: 'private prompt', partial: 'partial' };
    runtime.runs.set(run.runId, run);
    runtime.finishRun(run);
    assert.deepEqual(run.baselineMessages, []);
    assert.equal(run.prompt, '');
  }
  assert.equal(runtime.runs.size, 101);
  assert.ok(runtime.runs.has('active'));
  runtime.runs.set('expired', { runId: 'expired', terminal: true, updatedAt: new Date(0).toISOString() });
  runtime.pruneTerminalRuns();
  assert.equal(runtime.runs.has('expired'), false);
});
