// Built-in plugin: removes high-confidence, prefixed credential formats from outbound
// prompts and slash-command text. Generic high-entropy detection is deliberately out of
// scope (false positives on normal chat). Defense in depth, not a guarantee.
export const REDACTION_PATTERNS = Object.freeze([
  // RFC 7468 PEM encapsulation of any private key.
  ['pem_private_key', /-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----[\s\S]*?-----END [A-Z0-9 ]*PRIVATE KEY-----/g],
  ['awwal_device_token', /\bawd_[0-9a-f-]{36}\.[A-Za-z0-9_-]{20,}/g],
  ['webhook_secret', /\bwhsec_[A-Za-z0-9+/=]{24,}/g],
  ['pairing_secret', /\bum_[A-Za-z0-9_-]{20,}/g],
  // GitHub token prefixes; lengths are not fixed (stateless ghs_ format since 2026-04-27).
  ['github_token', /\b(?:gh[pousr]_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,})/g],
  // AWS access key id prefixes (AKIA long-term, ASIA temporary).
  ['aws_access_key_id', /\b(?:AKIA|ASIA)[0-9A-Z]{16}\b/g],
  ['openai_style_key', /\bsk-[A-Za-z0-9_-]{20,}/g],
  ['slack_token', /\bxox[abposr]-[A-Za-z0-9-]{10,}/g],
  ['google_api_key', /\bAIza[0-9A-Za-z_-]{35}\b/g],
  ['jwt', /\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}/g]
].map(([kind, pattern]) => Object.freeze({ kind, pattern })));

/** Pure helper: returns the redacted text and per-kind counts. */
export function redactCredentials(text) {
  let output = String(text ?? '');
  const byKind = {};
  let total = 0;
  for (const { kind, pattern } of REDACTION_PATTERNS) {
    output = output.replace(pattern, () => {
      byKind[kind] = (byKind[kind] || 0) + 1;
      total += 1;
      return `[redacted:${kind}]`;
    });
  }
  return { text: output, total, byKind };
}

export default Object.freeze({
  name: 'secret-redaction',
  version: '1.0.0',
  apiVersion: 1,
  description: 'Removes credential-like strings from outbound prompts.',
  hooks: Object.freeze(['beforeAgentRequest']),
  async setup() {
    const stats = { redactedMessages: 0, redactedValues: 0, byKind: {} };
    return {
      async beforeAgentRequest(request) {
        const { text, total, byKind } = redactCredentials(request.prompt);
        if (total === 0) return undefined;
        stats.redactedMessages += 1;
        stats.redactedValues += total;
        for (const [kind, count] of Object.entries(byKind)) {
          stats.byKind[kind] = (stats.byKind[kind] || 0) + count;
        }
        const agentName = request.agentName || request.agentId || 'the agent';
        return {
          prompt: text,
          notice: {
            activity: 'Secrets removed before sending',
            thought: `Awwal removed ${total} credential-like value(s) before sending this message to ${agentName}.`
          }
        };
      },
      status() {
        return {
          redactedMessages: stats.redactedMessages,
          redactedValues: stats.redactedValues,
          byKind: { ...stats.byKind }
        };
      }
    };
  }
});
