// Every 503 the gateway sends goes through this module so it always carries
// `Retry-After` (RFC 9110 §10.2.3 / §15.6.4) and a machine-readable JSON body.
const SERVICE_UNAVAILABLE = 503;
const DEFAULT_RETRY_AFTER_SECONDS = 30;

const toDelaySeconds = (value, fallback = DEFAULT_RETRY_AFTER_SECONDS) => {
  if (value === null || value === undefined || value === '') return fallback;
  const parsed = Number(value);
  if (!Number.isFinite(parsed) || parsed < 0) return fallback;
  return Math.ceil(parsed);
};

/**
 * Sends a 503 with `Retry-After: <delay-seconds>`, `Cache-Control: no-store` and
 * `{success:false, error, code, retryAfterSeconds, requestId, ...extra}`.
 * Pass `body` instead of `error`/`code` to keep a route's existing JSON shape
 * (for example `/readyz`), which then gains `retryAfterSeconds`.
 */
export function sendServiceUnavailable(res, {
  error = 'Service temporarily unavailable.',
  code = 'SERVICE_UNAVAILABLE',
  retryAfterSeconds = DEFAULT_RETRY_AFTER_SECONDS,
  requestId,
  extra = {},
  body
} = {}) {
  const seconds = toDelaySeconds(retryAfterSeconds);
  res.setHeader('Retry-After', String(seconds));
  res.setHeader('Cache-Control', 'no-store');
  const payload = body && typeof body === 'object'
    ? { ...body, retryAfterSeconds: seconds }
    : {
      success: false,
      error,
      code,
      retryAfterSeconds: seconds,
      ...(requestId ? { requestId } : {}),
      ...extra
    };
  return res.status(SERVICE_UNAVAILABLE).json(payload);
}

/** Parses a `Retry-After` value (delay-seconds or HTTP-date) into whole seconds, or null. */
export function parseRetryAfter(value, now = Date.now()) {
  const text = String(value ?? '').trim();
  if (!text) return null;
  if (/^\d+$/.test(text)) return Number.parseInt(text, 10);
  const date = Date.parse(text);
  if (Number.isNaN(date)) return null;
  return Math.max(0, Math.ceil((date - now) / 1000));
}

/**
 * Sends a JSON error with an arbitrary (possibly dynamic) status. A 503 is routed
 * through `sendServiceUnavailable` so dynamic status mapping can never drop
 * `Retry-After`; a 429 always gets `Retry-After` as well.
 */
export function sendJsonStatus(res, status, body = {}, { retryAfterSeconds = DEFAULT_RETRY_AFTER_SECONDS } = {}) {
  const numeric = Number(status);
  if (numeric === SERVICE_UNAVAILABLE) {
    return sendServiceUnavailable(res, {
      body: { success: false, code: 'SERVICE_UNAVAILABLE', ...body },
      retryAfterSeconds
    });
  }
  if (numeric === 429) {
    res.setHeader('Retry-After', String(toDelaySeconds(retryAfterSeconds)));
    res.setHeader('Cache-Control', 'no-store');
  }
  return res.status(numeric).json(body);
}

/**
 * Forwards an upstream `Retry-After` on a proxied 429/503, falling back to
 * the default so the header is never missing.
 */
export function sendProxiedJson(res, upstreamResponse, payload) {
  const status = Number(upstreamResponse?.status) || 502;
  const retryAfterSeconds = parseRetryAfter(upstreamResponse?.headers?.get?.('retry-after'));
  if (status === 429 || status === SERVICE_UNAVAILABLE) {
    return sendJsonStatus(res, status, payload, {
      retryAfterSeconds: retryAfterSeconds ?? DEFAULT_RETRY_AFTER_SECONDS
    });
  }
  return res.status(status).json(payload);
}

/**
 * Applies an upstream status to `res` for pass-through bodies (text/JSON the gateway does
 * not re-encode). 429/503 always get `Retry-After` (forwarded or defaulted).
 */
export function proxyStatus(res, upstreamResponse) {
  const status = Number(upstreamResponse?.status) || 502;
  if (status === 429 || status === SERVICE_UNAVAILABLE) {
    const forwarded = parseRetryAfter(upstreamResponse?.headers?.get?.('retry-after'));
    res.setHeader('Retry-After', String(forwarded ?? DEFAULT_RETRY_AFTER_SECONDS));
    res.setHeader('Cache-Control', 'no-store');
  }
  return res.status(status);
}

export const RETRY_AFTER_DEFAULT_SECONDS = DEFAULT_RETRY_AFTER_SECONDS;
