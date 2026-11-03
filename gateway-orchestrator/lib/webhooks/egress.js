import dns from 'node:dns';
import http from 'node:http';
import https from 'node:https';
import net from 'node:net';
import { parseRetryAfter } from '../httpErrors.js';

// SSRF-safe webhook egress (OWASP SSRF Prevention Cheat Sheet): http(s) only, no
// userinfo/fragment, every resolved A/AAAA address must be public, the socket connects
// only to the validated address (custom `lookup`), and redirects are never followed
// (`http.request` does not follow them).

export const USER_AGENT = 'Awwal-Gateway-Webhooks/1';
const MAX_URL_LENGTH = 2048;
const MAX_RESPONSE_BYTES = 4096;
const BLOCKED_HOSTNAMES = new Set(['localhost', 'metadata.google.internal', 'metadata.amazonaws.com']);

export class WebhookUrlError extends Error {
  constructor(message) {
    super(message);
    this.name = 'WebhookUrlError';
    this.code = 'WEBHOOK_URL_INVALID';
  }
}

export class WebhookDeliveryError extends Error {
  constructor(code, message = code) {
    super(message);
    this.name = 'WebhookDeliveryError';
    this.code = code;
  }
}

const createBlockList = () => {
  const list = new net.BlockList();
  [
    ['0.0.0.0', 8], ['10.0.0.0', 8], ['100.64.0.0', 10], ['127.0.0.0', 8], ['169.254.0.0', 16],
    ['172.16.0.0', 12], ['192.0.0.0', 24], ['192.168.0.0', 16], ['198.18.0.0', 15],
    ['224.0.0.0', 4], ['240.0.0.0', 4]
  ].forEach(([network, prefix]) => list.addSubnet(network, prefix, 'ipv4'));
  list.addAddress('169.254.169.254', 'ipv4');
  list.addAddress('255.255.255.255', 'ipv4');
  [
    ['::', 128], ['::1', 128], ['fc00::', 7], ['fe80::', 10], ['ff00::', 8]
  ].forEach(([network, prefix]) => list.addSubnet(network, prefix, 'ipv6'));
  return list;
};

export const PRIVATE_BLOCK_LIST = createBlockList();

/** True when the IP literal is loopback, private, link-local, CGNAT, benchmark, multicast or reserved. */
export function isBlockedAddress(address) {
  const value = String(address || '').replace(/^\[|\]$/g, '');
  const family = net.isIP(value);
  if (family === 0) return true;
  return PRIVATE_BLOCK_LIST.check(value, family === 6 ? 'ipv6' : 'ipv4');
}

const hostnameOf = (parsed) => parsed.hostname.replace(/^\[|\]$/g, '').toLowerCase().replace(/\.$/, '');

/** Validates a user-supplied webhook URL. Throws WebhookUrlError with a human message. */
export function validateWebhookUrl(url, { allowHttp = false, allowPrivate = false } = {}) {
  const raw = typeof url === 'string' ? url.trim() : '';
  if (!raw) throw new WebhookUrlError('A webhook URL is required.');
  if (raw.length > MAX_URL_LENGTH) throw new WebhookUrlError('The webhook URL is longer than 2048 characters.');
  let parsed;
  try {
    parsed = new URL(raw);
  } catch {
    throw new WebhookUrlError('The webhook URL is not a valid absolute URL.');
  }
  if (parsed.protocol !== 'https:' && !(allowHttp && parsed.protocol === 'http:')) {
    throw new WebhookUrlError(allowHttp ? 'The webhook URL must use http or https.' : 'The webhook URL must use https.');
  }
  if (parsed.username || parsed.password) throw new WebhookUrlError('The webhook URL must not contain credentials.');
  if (raw.includes('#')) throw new WebhookUrlError('The webhook URL must not contain a fragment.');
  const hostname = hostnameOf(parsed);
  if (!hostname) throw new WebhookUrlError('The webhook URL needs a host.');
  if (!allowPrivate) {
    if (BLOCKED_HOSTNAMES.has(hostname) || hostname.endsWith('.localhost') || hostname.endsWith('.internal')) {
      throw new WebhookUrlError('The webhook URL points to a local or internal host.');
    }
    if (net.isIP(hostname) && isBlockedAddress(hostname)) {
      throw new WebhookUrlError('The webhook URL points to a private or reserved address.');
    }
  }
  return parsed;
}

/**
 * `lookup` for http.request/net.connect: resolves every A/AAAA record and rejects if ANY is
 * blocked, so the socket can only connect to an address that was checked (no DNS rebinding
 * window between check and connect). Supports both the single-address and `all: true`
 * callback shapes (Node's happy-eyeballs path asks for all addresses).
 */
export function createGuardedLookup({ allowPrivate = false, resolver = dns.lookup } = {}) {
  return (hostname, options, callback) => {
    const done = typeof options === 'function' ? options : callback;
    const opts = typeof options === 'object' && options !== null ? options : {};
    resolver(hostname, { all: true, family: opts.family || 0 }, (error, addresses) => {
      if (error) return done(error);
      const list = (Array.isArray(addresses) ? addresses : [{ address: addresses, family: net.isIP(addresses) }])
        .filter((entry) => entry && entry.address);
      if (list.length === 0) return done(new WebhookDeliveryError('DNS_BLOCKED', 'Webhook host has no addresses.'));
      if (!allowPrivate && list.some((entry) => isBlockedAddress(entry.address))) {
        return done(new WebhookDeliveryError('DNS_BLOCKED', 'Webhook host resolves to a private or reserved address.'));
      }
      const validated = list.map((entry) => ({ address: entry.address, family: entry.family || net.isIP(entry.address) }));
      if (opts.all) return done(null, validated);
      return done(null, validated[0].address, validated[0].family);
    });
  };
}

const TLS_ERROR = /^(?:ERR_TLS_|ERR_SSL_|CERT_|UNABLE_TO_|DEPTH_ZERO_SELF_SIGNED_CERT|SELF_SIGNED_CERT|HOSTNAME_MISMATCH)/;

export function classifyDeliveryError(error) {
  if (error instanceof WebhookDeliveryError) return error.code;
  const code = String(error?.code || '');
  if (code === 'DNS_BLOCKED') return 'DNS_BLOCKED';
  if (code === 'TIMEOUT' || code === 'ETIMEDOUT' || error?.name === 'TimeoutError') return 'TIMEOUT';
  if (TLS_ERROR.test(code)) return 'TLS';
  return 'CONNECTION';
}

/**
 * POSTs `body` once. Never follows redirects, reads at most 4 KiB of the response (discarded),
 * and resolves `{ statusCode, retryAfterSeconds, durationMs }` or rejects with a
 * WebhookDeliveryError whose `code` is DNS_BLOCKED | TIMEOUT | CONNECTION | TLS.
 */
export function deliver({
  url,
  headers = {},
  body,
  timeoutMs = 15_000,
  allowPrivate = false,
  lookup = createGuardedLookup({ allowPrivate }),
  signal,
  now = () => Date.now()
}) {
  const startedAt = now();
  return new Promise((resolve, reject) => {
    let parsed;
    try {
      parsed = new URL(url);
    } catch {
      reject(new WebhookDeliveryError('CONNECTION', 'Invalid webhook URL.'));
      return;
    }
    const hostname = hostnameOf(parsed);
    // net.connect skips `lookup` for IP literals, so they are checked here.
    if (!allowPrivate && net.isIP(hostname) && isBlockedAddress(hostname)) {
      reject(new WebhookDeliveryError('DNS_BLOCKED', 'Webhook address is private or reserved.'));
      return;
    }
    const payload = Buffer.from(String(body ?? ''), 'utf8');
    const transport = parsed.protocol === 'https:' ? https : http;
    let settled = false;
    let timer = null;
    const finish = (fn, value) => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      fn(value);
    };
    const request = transport.request(parsed, {
      method: 'POST',
      agent: false,
      lookup,
      signal,
      headers: {
        ...headers,
        'content-type': 'application/json',
        'user-agent': USER_AGENT,
        'content-length': String(payload.length)
      }
    }, (response) => {
      let received = 0;
      const complete = () => finish(resolve, {
        statusCode: response.statusCode,
        retryAfterSeconds: parseRetryAfter(response.headers['retry-after']),
        durationMs: Math.max(0, now() - startedAt)
      });
      response.on('data', (chunk) => {
        received += chunk.length;
        if (received >= MAX_RESPONSE_BYTES) {
          complete();
          response.destroy();
        }
      });
      response.on('end', complete);
      response.on('close', complete);
      response.on('error', complete);
    });
    timer = setTimeout(() => {
      request.destroy(new WebhookDeliveryError('TIMEOUT', 'Webhook receiver timed out.'));
    }, timeoutMs);
    timer.unref?.();
    request.on('error', (error) => {
      finish(reject, error instanceof WebhookDeliveryError ? error : new WebhookDeliveryError(classifyDeliveryError(error)));
    });
    request.end(payload);
  });
}
