import crypto from 'node:crypto';

// Standard Webhooks symmetric signatures (v1 = HMAC-SHA256). The reference library strips
// `whsec_` and base64-decodes the rest to get the HMAC key; the signed content is
// `${msgId}.${timestamp}.${body}` and the exact signed bytes must be sent.
const SECRET_PREFIX = 'whsec_';

export const generateSecret = () => `${SECRET_PREFIX}${crypto.randomBytes(32).toString('base64')}`;

export const decodeSecret = (secret) => {
  const value = String(secret || '');
  const encoded = value.startsWith(SECRET_PREFIX) ? value.slice(SECRET_PREFIX.length) : value;
  return Buffer.from(encoded, 'base64');
};

export const newMessageId = () => `msg_${crypto.randomBytes(16).toString('base64url')}`;

export function signatureFor({ secret, msgId, timestamp, body }) {
  const digest = crypto.createHmac('sha256', decodeSecret(secret))
    .update(`${msgId}.${timestamp}.${body}`)
    .digest('base64');
  return `v1,${digest}`;
}

/** Space-separated `v1,<b64>` entries (one per active secret, e.g. during rotation). */
export function signatureHeader(secrets, { msgId, timestamp, body }) {
  return secrets
    .filter(Boolean)
    .map((secret) => signatureFor({ secret, msgId, timestamp, body }))
    .join(' ');
}
