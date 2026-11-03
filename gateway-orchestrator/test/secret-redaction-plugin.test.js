import assert from 'node:assert/strict';
import test from 'node:test';
import secretRedaction, { redactCredentials } from '../plugins/secret-redaction/index.js';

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
