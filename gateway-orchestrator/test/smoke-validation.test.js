import assert from 'node:assert/strict';
import test from 'node:test';
import { validateSmokeStream } from '../../scripts/gateway-smoke.mjs';
const frame = (type, payload) => `data: ${JSON.stringify({ type, payload })}\n\n`;
test('smoke accepts real response text without assuming a mock greeting', () => {
  assert.equal(validateSmokeStream(frame('TEXT_FRAME', { text: 'A real agent response.' })), 1);
});
test('smoke fails when failed activity accompanies text or frames are malformed', () => {
  assert.throws(() => validateSmokeStream(frame('THOUGHT_FRAME', { state: 'FAILED' }) + frame('TEXT_FRAME', { text: 'error' })), /failed stream/);
  assert.throws(() => validateSmokeStream('data: broken\n\n'), SyntaxError);
  assert.throws(() => validateSmokeStream(frame('THOUGHT_FRAME', { state: 'RUNNING' })), /no response text/);
});
