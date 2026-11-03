// Built-in plugin: removes high-confidence, prefixed credential formats from outbound
// prompts and slash-command text. Generic high-entropy detection is deliberately out of
// scope (false positives on normal chat). Defense in depth, not a guarantee.
//
// Every detector runs in linear time. The plugin runs synchronously on the main thread, and
// the host's 500 ms hook timeout cannot interrupt synchronous work, so a super-linear
// (backtracking) pattern would let one 1 MB prompt stall every stream on the gateway.
// Rules: no lazy `[\s\S]*?` bodies, and an unbounded segment that must be followed by a
// delimiter may only start at the beginning of a token run (see `jwt`).

/** Larger inputs are rejected (fail closed) instead of scanned; matches the 1 MB JSON body limit. */
export const MAX_REDACTION_INPUT_CHARS = 1024 * 1024;

const BASE64URL_RUN_START = '(?<![A-Za-z0-9_-])';
/** At least 8 base64url chars, consumed atomically: the lookahead captures the whole run, the backreference eats it. */
const atomicSegment = (group) => `(?=([A-Za-z0-9_-]{8,}))\\${group}`;

export const REDACTION_PATTERNS = Object.freeze([
  // RFC 7468 PEM encapsulation of any private key. Matched by a single-pass marker scan
  // (redactPemPrivateKeys) instead of a lazy body regex, which is quadratic on repeated BEGIN lines.
  ['pem_private_key', /-----(BEGIN|END) [A-Z0-9 ]*PRIVATE KEY-----/g],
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
  // JWS compact serialization (RFC 7515 §7.1): three base64url segments; the header is JSON, so it
  // starts with "eyJ". A match may only start where a base64url run starts (lookbehind), so the
  // engine never rescans the same run from every inner "eyJ" (`'eyJ-'.repeat(n)` was quadratic).
  // Each segment is consumed atomically via the lookahead + backreference idiom (JS has no
  // possessive quantifiers); the segment class excludes ".", so this matches the same strings.
  ['jwt', new RegExp(`${BASE64URL_RUN_START}eyJ${atomicSegment(1)}\\.${atomicSegment(2)}\\.${atomicSegment(3)}`, 'g')]
].map(([kind, pattern]) => Object.freeze({ kind, pattern })));

/**
 * Single pass over BEGIN/END markers: from the first unmatched BEGIN, redact through the next
 * END (the same pairing as the lazy `BEGIN…?END` regex, without rescanning the body per BEGIN).
 */
const redactPemPrivateKeys = (text, pattern, count) => {
  const marker = new RegExp(pattern.source, 'g');
  let output = '';
  let cursor = 0;
  let openAt = -1;
  for (const match of text.matchAll(marker)) {
    if (match[1] === 'BEGIN') {
      if (openAt < 0) openAt = match.index;
    } else if (openAt >= 0) {
      output += `${text.slice(cursor, openAt)}[redacted:pem_private_key]`;
      cursor = match.index + match[0].length;
      openAt = -1;
      count();
    }
  }
  return cursor === 0 ? text : output + text.slice(cursor);
};

/** Pure helper: returns the redacted text and per-kind counts. Throws above MAX_REDACTION_INPUT_CHARS. */
export function redactCredentials(text) {
  let output = String(text ?? '');
  if (output.length > MAX_REDACTION_INPUT_CHARS) {
    throw new RangeError('Text is too large to scan for credentials.');
  }
  const byKind = {};
  let total = 0;
  const counter = (kind) => () => {
    byKind[kind] = (byKind[kind] || 0) + 1;
    total += 1;
  };
  for (const { kind, pattern } of REDACTION_PATTERNS) {
    const count = counter(kind);
    if (kind === 'pem_private_key') {
      output = redactPemPrivateKeys(output, pattern, count);
      continue;
    }
    output = output.replace(pattern, () => {
      count();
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
