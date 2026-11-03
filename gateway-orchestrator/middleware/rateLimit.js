import rateLimit, { ipKeyGenerator } from 'express-rate-limit';

// IETF draft-ietf-httpapi-ratelimit-headers (express-rate-limit `standardHeaders: 'draft-8'`):
// every limiter appends one named member to the combined `RateLimit` and `RateLimit-Policy`
// fields, so stacked limiters stay distinguishable instead of overwriting each other.
const MINUTE_MS = 60 * 1000;

export const DEFAULT_RATE_LIMITS = Object.freeze({
  api: Object.freeze({ limit: 120, windowMs: 15 * MINUTE_MS, partition: 'ip' }),
  setup: Object.freeze({ limit: 30, windowMs: 15 * MINUTE_MS, partition: 'ip' }),
  'chat-stream': Object.freeze({ limit: 60, windowMs: MINUTE_MS, partition: 'principal' })
});

/** Public policy list for /api/system/status and the OpenAPI document. */
export const rateLimitPolicies = Object.freeze(Object.entries(DEFAULT_RATE_LIMITS).map(([name, policy]) => Object.freeze({
  name,
  limit: policy.limit,
  windowSeconds: Math.ceil(policy.windowMs / 1000),
  partition: policy.partition
})));

const ipKey = (req) => ipKeyGenerator(req.ip || req.socket?.remoteAddress || '', 56);

/**
 * Authenticated principal key (RFC 6585 §4 lets the server identify the user "by its
 * authentication credentials"). The limiter hashes it before it reaches `pk`.
 */
export const principalRateLimitKey = (req) => {
  const auth = req.awwalAuth;
  if (auth?.type === 'device' && auth.deviceId) return `device:${auth.deviceId}`;
  if (auth?.type === 'operator') return 'operator';
  return `ip:${ipKey(req)}`;
};

const retryAfterSecondsFrom = (res, fallbackSeconds) => {
  const header = Number.parseInt(String(res.getHeader('Retry-After') ?? ''), 10);
  return Number.isInteger(header) && header >= 0 ? header : fallbackSeconds;
};

/** Shared 429 handler. express-rate-limit has already set `Retry-After` when this runs. */
export const createRateLimitedHandler = (policy) => (req, res, _next, options) => {
  const fallback = Math.ceil((options?.windowMs || MINUTE_MS) / 1000);
  const retryAfterSeconds = retryAfterSecondsFrom(res, fallback);
  res.setHeader('Retry-After', String(retryAfterSeconds));
  // RFC 6585 §4: a 429 MUST NOT be stored by a cache.
  res.setHeader('Cache-Control', 'no-store');
  res.status(429).json({
    success: false,
    error: `Too many requests. Try again in ${retryAfterSeconds} seconds.`,
    code: 'RATE_LIMITED',
    policy,
    retryAfterSeconds,
    requestId: req.awwalRequestId
  });
};

const buildLimiter = ({ policy, limit, windowMs, keyGenerator }) => rateLimit({
  windowMs,
  limit,
  standardHeaders: 'draft-8',
  legacyHeaders: false,
  identifier: policy,
  keyGenerator,
  handler: createRateLimitedHandler(policy)
});

/**
 * Factory used by the gateway and by tests (tiny limits). `windowMs` overrides every window.
 */
export function createRateLimiters({
  apiLimit = DEFAULT_RATE_LIMITS.api.limit,
  setupLimit = DEFAULT_RATE_LIMITS.setup.limit,
  chatLimit = DEFAULT_RATE_LIMITS['chat-stream'].limit,
  windowMs
} = {}) {
  return {
    authRateLimiter: buildLimiter({
      policy: 'api',
      limit: apiLimit,
      windowMs: windowMs || DEFAULT_RATE_LIMITS.api.windowMs,
      keyGenerator: ipKey
    }),
    setupCodeRateLimiter: buildLimiter({
      policy: 'setup',
      limit: setupLimit,
      windowMs: windowMs || DEFAULT_RATE_LIMITS.setup.windowMs,
      keyGenerator: ipKey
    }),
    chatStreamRateLimiter: buildLimiter({
      policy: 'chat-stream',
      limit: chatLimit,
      windowMs: windowMs || DEFAULT_RATE_LIMITS['chat-stream'].windowMs,
      keyGenerator: principalRateLimitKey
    })
  };
}

export const {
  authRateLimiter,
  setupCodeRateLimiter,
  chatStreamRateLimiter
} = createRateLimiters();
