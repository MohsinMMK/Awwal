import assert from 'node:assert/strict';
import { performance } from 'node:perf_hooks';
import test from 'node:test';
import secretRedaction, { MAX_REDACTION_INPUT_CHARS, redactCredentials } from '../plugins/secret-redaction/index.js';

const repeat = (char, count) => char.repeat(count);

const positives = [
  ['pem_private_key', '-----BEGIN RSA PRIVATE KEY-----\nMIIEow\n-----END RSA PRIVATE KEY-----'],
  ['pem_private_key', '-----BEGIN PRIVATE KEY-----\nabc\n-----END PRIVATE KEY-----'],
  ['awwal_device_token', `awd_123e4567-e89b-42d3-a456-426614174000.${repeat('A', 43)}`],
  ['webhook_secret', `whsec_${repeat('M', 32)}`],
  ['pairing_secret', `um_${repeat('b', 24)}`],
  ['github_token', `ghp_${repeat('a', 36)}`],
  ['github_token', `ghs_${repeat('Z', 60)}`],
  ['github_token', `github_pat_${repeat('1', 22)}_${repeat('x', 59)}`],
  ['aws_access_key_id', 'AKIAIOSFODNN7EXAMPLE'],
  ['aws_access_key_id', 'ASIAIOSFODNN7EXAMPLE'],
  ['openai_style_key', `sk-${repeat('q', 32)}`],
  ['slack_token', 'xoxb-1234567890-abcdef'],
  ['google_api_key', `AIza${repeat('S', 35)}`],
  ['jwt', 'eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTYifQ.abcdefghijklmnop']
];

for (const [kind, value] of positives) {
  test(`redacts ${kind}: ${value.slice(0, 16)}…`, () => {
    const result = redactCredentials(`please use ${value} for this`);
    assert.equal(result.total, 1);
    assert.deepEqual(result.byKind, { [kind]: 1 });
    assert.equal(result.text, `please use [redacted:${kind}] for this`);
    assert.equal(result.text.includes(value), false);
  });
}

const negatives = [
  'Hello Hermes, can you summarize the meeting notes from yesterday?',
  'sk without a dash: sk_live_is_not_matched and skeleton keys',
  'short tokens like ghp_abc or sk-short are fine',
  'see https://github.com/ghp for details',
  'AKIA alone, or AKIAshort, is not a key',
  'My JWT question: what does eyJ mean?',
  'whsec_short'
];

for (const text of negatives) {
  test(`leaves normal text alone: ${text.slice(0, 30)}…`, () => {
    const result = redactCredentials(text);
    assert.equal(result.total, 0);
    assert.equal(result.text, text);
  });
}

test('multiple values are counted per kind and the output is idempotent', () => {
  const input = `ghp_${repeat('a', 36)} and ghp_${repeat('b', 36)} plus AKIAIOSFODNN7EXAMPLE`;
  const first = redactCredentials(input);
  assert.equal(first.total, 3);
  assert.deepEqual(first.byKind, { github_token: 2, aws_access_key_id: 1 });
  const second = redactCredentials(first.text);
  assert.equal(second.total, 0, '[redacted:x] is never re-matched');
  assert.equal(second.text, first.text);
});

test('the plugin returns a notice with the count and tracks status', async () => {
  const instance = await secretRedaction.setup({});
  assert.equal(await instance.beforeAgentRequest({ prompt: 'no secrets here', agentName: 'Hermes' }), undefined);
  const result = await instance.beforeAgentRequest({ prompt: `token ghp_${repeat('c', 40)} and sk-${repeat('d', 24)}`, agentName: 'Hermes' });
  assert.equal(result.prompt, 'token [redacted:github_token] and [redacted:openai_style_key]');
  assert.deepEqual(result.notice, {
    activity: 'Secrets removed before sending',
    thought: 'Awwal removed 2 credential-like value(s) before sending this message to Hermes.'
  });
  assert.deepEqual(instance.status(), {
    redactedMessages: 1,
    redactedValues: 2,
    byKind: { github_token: 1, openai_style_key: 1 }
  });
  assert.deepEqual(secretRedaction.hooks, ['beforeAgentRequest']);
  assert.equal(secretRedaction.apiVersion, 1);
});

// Regression: the plugin runs synchronously on the event loop and the host's 500 ms hook timeout
// cannot interrupt it, so every detector must stay linear on adversarial 1 MiB input.
const MIB = 1024 * 1024;
const adversarial = [
  'eyJ-', 'eyJ', 'eyJaaaaaaaa.', 'eyJaaaaaaaaaa.bbbbbbbbbb.',
  '-----BEGIN PRIVATE KEY-----', '-----BEGIN RSA PRIVATE KEY----- ', '-----BEGIN ', 'PRIVATE KEY ',
  'awd_123e4567-e89b-42d3-a456-426614174000.', 'um-', 'ghp-', 'sk', 'xoxb', 'AIza', 'AKIA'
];

for (const unit of adversarial) {
  test(`stays linear on a 1 MiB repetition of ${JSON.stringify(unit)}`, () => {
    const input = unit.repeat(Math.floor(MIB / unit.length));
    const started = performance.now();
    redactCredentials(input);
    const elapsedMs = performance.now() - started;
    // Linear scans take ~5-30 ms here; the old jwt/PEM patterns took 16-60 s at this size.
    assert.ok(elapsedMs < 500, `${elapsedMs.toFixed(0)} ms`);
  });
}

test('JWT and PEM detection keep the old matches after the linear rewrite', () => {
  const jwt = 'eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTYifQ.abcdefghijklmnop';
  assert.equal(redactCredentials(`Bearer ${jwt}`).text, 'Bearer [redacted:jwt]');
  assert.equal(redactCredentials(`token=${jwt}&x=1`).text, 'token=[redacted:jwt]&x=1');
  // A short first candidate must not hide a real token that follows it.
  assert.equal(redactCredentials(`eyJshort.x.${jwt}`).text, 'eyJshort.x.[redacted:jwt]');
  assert.equal(redactCredentials('eyJaaaaaaaa.bbbbbbbb').total, 0, 'two segments are not a JWS');

  const pem = '-----BEGIN EC PRIVATE KEY-----\nMHc\n-----END EC PRIVATE KEY-----';
  const two = redactCredentials(`a ${pem} b ${pem} c`);
  assert.equal(two.text, 'a [redacted:pem_private_key] b [redacted:pem_private_key] c');
  assert.equal(two.byKind.pem_private_key, 2);
  // Repeated BEGIN lines pair with the first END, exactly like the lazy regex did.
  assert.equal(redactCredentials(`-----BEGIN PRIVATE KEY----- x ${pem} tail`).text, '[redacted:pem_private_key] tail');
  assert.equal(redactCredentials('-----BEGIN PRIVATE KEY-----\nno end marker').total, 0);
  assert.equal(redactCredentials('-----END PRIVATE KEY----- only').total, 0);
});

test('input above the scan bound fails closed instead of being forwarded unscanned', async () => {
  const instance = await secretRedaction.setup({});
  await assert.rejects(() => instance.beforeAgentRequest({ prompt: 'a'.repeat(MAX_REDACTION_INPUT_CHARS + 1) }), RangeError);
});
