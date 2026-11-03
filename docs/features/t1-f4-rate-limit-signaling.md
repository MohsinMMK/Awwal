# T1-F4 — Standard rate-limit signaling (IETF RateLimit fields + Retry-After)

## What it does (user-facing)

When the phone (or any API client) hits a gateway limit it now receives a precise wait time
instead of a generic failure. Every `429 Too Many Requests` and every `503 Service Unavailable`
carries a `Retry-After` header (integer delay-seconds) and a JSON body with a machine-readable
`code` and `retryAfterSeconds`. The Android client (track T6) uses this to show
"Too many requests, try again in N s" and to schedule its retry.

## How it works

### Limiters (`gateway-orchestrator/middleware/rateLimit.js`)

| Policy (`identifier`) | Mount | Limit / window | Partition key |
| --- | --- | --- | --- |
| `api` | `app.use('/api/', …)` (pre-auth brute-force guard) | 120 / 15 min | `ipKeyGenerator(req.ip, 56)` |
| `setup` | `/api/setup/exchange`, `/api/setup/local-exchange`, `/api/setup/codes`, `/api/setup/codes/:code` | 30 / 15 min | IP |
| `chat-stream` | `GET`/`POST /api/chat/stream`, **after** `requirePhoneScope('chat:write')` | 60 / 1 min | authenticated principal: `device:<deviceId>` or `operator` |

- All limiters use `standardHeaders: 'draft-8'`, `legacyHeaders: false` and a named `identifier`.
  The previous code used `standardHeaders: true`, which express-rate-limit 8.7.3 maps to **draft-6**
  (`setHeader`), so stacked limiters overwrote each other's fields. Draft-8 uses `res.append`, so a
  chat request carries two list members:

  ```
  RateLimit: "api"; r=118; t=840
  RateLimit: "chat-stream"; r=59; t=60
  RateLimit-Policy: "api"; q=120; w=900; pk=:Hc1mJ3x9e8Zp:
  RateLimit-Policy: "chat-stream"; q=60; w=60; pk=:Yb0gW1g2kZ4p:
  ```

  (HTTP clients typically fold the repeated field lines into one comma-separated list; note the
  space after each `;`, which RFC 9651 `parameters = *( ";" *SP parameter )` allows.)
- The chat limiter now runs after authentication, so unauthenticated callers cannot burn a
  device's quota and random tokens cannot rotate keys (they get `401` first). The library hashes
  the principal key into `pk`, so no device id is revealed.
- `createRateLimiters({ apiLimit, setupLimit, chatLimit, windowMs })` builds the limiters (tests use
  tiny limits). `rateLimitPolicies` exposes `[{name, limit, windowSeconds, partition}]` for
  `/api/system/status` and the OpenAPI document (F5).
- Shared 429 handler (`createRateLimitedHandler(policy)`): reads the `Retry-After` the library set
  before the handler runs, adds `Cache-Control: no-store` (RFC 6585 §4), and answers:

  ```json
  { "success": false, "error": "Too many requests. Try again in 42 seconds.",
    "code": "RATE_LIMITED", "policy": "chat-stream", "retryAfterSeconds": 42, "requestId": "…" }
  ```

### 503 helper (`gateway-orchestrator/lib/httpErrors.js`)

- `sendServiceUnavailable(res, { error, code, retryAfterSeconds, requestId, extra, body })` sets
  `Retry-After`, `Cache-Control: no-store` and JSON `{success:false, error, code, retryAfterSeconds, requestId, ...extra}`.
  With `body` it keeps an existing route shape and only adds `retryAfterSeconds` (used by `/readyz`).
- `sendJsonStatus(res, status, body, { retryAfterSeconds })` is used wherever a status is computed
  at runtime (bridge run status, session errors, mock commands, the global error handler). A computed
  503 is routed through `sendServiceUnavailable`; a computed 429 also gets `Retry-After`.
- `sendProxiedJson(res, upstreamResponse, payload)` and `proxyStatus(res, upstreamResponse)` forward an
  upstream `Retry-After` on proxied 429/503 responses (`routes/agents.js` `proxyAgentJson` users,
  `/api/agents/:agentId/commands/execute`, `/api/chat/action`, `/api/chat/runs/:runId`), defaulting to
  30 s when the upstream did not send one.
- `parseRetryAfter(value)` accepts delay-seconds and HTTP-date (RFC 9110 §10.2.3).

| Site | `code` | Retry-After |
| --- | --- | --- |
| `lib/healthRoutes.js` `/readyz` not ready | – (keeps `{status:"not_ready", checks}` + `retryAfterSeconds`) | 5; 10 while draining |
| `adapters/awwalAgentContract.js` `requireBridgeAuth` without key | `BRIDGE_NOT_CONFIGURED` | 300 |
| `routes/devices.js` `/api/setup/exchange` without cloud verifier | `CLOUD_PAIRING_NOT_CONFIGURED` | 300 |
| `setup/mobileSetupRoutes.js` identity not enrolled (×2) | `GATEWAY_NOT_ENROLLED` | 60 |
| `setup/mobileSetupRoutes.js` connect-hermes RPC unavailable | `HERMES_RPC_UNAVAILABLE` | 15 |
| `routes/webhooks.js` disabled (F2) | `WEBHOOKS_DISABLED` | 300 |
| any computed 503 (`sendJsonStatus`) | `SERVICE_UNAVAILABLE` unless the body has one | 30 or forwarded |

Existing JSON keys (`error`, `success`) are preserved, so Android parsers reading `error` keep working.

### CORS

`server.js` passes `exposedHeaders: ['Retry-After', 'RateLimit', 'RateLimit-Policy', 'X-Request-Id', 'Awwal-Stream-Id', 'Awwal-Resume-Status']`
to `cors()`, so browser clients can read them (`Access-Control-Expose-Headers`).

### Client guidance

1. Prefer `Retry-After` (the IETF draft says it MUST take precedence over `RateLimit`).
2. Otherwise use the `t` parameter of the matching `RateLimit` member.
3. Add jitter (for example ±10 %) before retrying, and never retry faster than the hint.

## Official references used

- https://express-rate-limit.mintlify.app/reference/configuration (`standardHeaders`, `identifier`, `keyGenerator`/`ipKeyGenerator`, `handler`)
- `node_modules/express-rate-limit/dist/index.mjs` 8.7.3 (`setDraft8Headers`, `setRetryAfterHeader`, `standardHeaders === true` → draft-6)
- https://datatracker.ietf.org/doc/draft-ietf-httpapi-ratelimit-headers/
- https://www.rfc-editor.org/rfc/rfc9110#section-10.2.3 and https://www.rfc-editor.org/rfc/rfc9110#section-15.6.4
- https://www.rfc-editor.org/rfc/rfc6585#section-4
- https://expressjs.com/en/resources/middleware/cors.html (`exposedHeaders`)

## Configuration

No new environment variables. Limits are constants (visible in `/api/system/status` → `rateLimits`).

## Tests

- `test/rate-limit-headers.test.js`: draft-8 field shapes, two list members for stacked limiters,
  429 with `Retry-After` = `retryAfterSeconds`, `Cache-Control: no-store`, no `X-RateLimit-*`/draft-6 fields,
  per-device chat quota, published policies.
- `test/retry-after.test.js`: every 503 site (readyz, bridge auth, cloud exchange, not-enrolled, connect-hermes via DI),
  the dynamic helpers (`sendJsonStatus`, `sendProxiedJson`, `proxyStatus`), `parseRetryAfter`, and a **source guard**:
  no `.js` file outside `lib/httpErrors.js` (tests excluded) contains a literal 503 status call or a dynamic
  `.status(<expression>)` call. This covers critic note 2 (a dynamic `res.status(err.status)` can no longer bypass the helper).
- `test/health-routes.test.js` (updated): the readyz 503 body now also has `retryAfterSeconds` and a `Retry-After` header.

## Manual verification

```bash
# Burst the chat limiter with a device token (61 requests in a minute):
for i in $(seq 1 61); do curl -s -o /dev/null -w '%{http_code} ' \
  -H "Authorization: Bearer $AWD" "https://gateway.example/api/chat/stream?prompt=hi"; done
curl -si -H "Authorization: Bearer $AWD" "https://gateway.example/api/chat/stream?prompt=hi" | grep -iE '^(retry-after|ratelimit)'
# Readiness while Hermes is down:
curl -si https://gateway.example/readyz | grep -i retry-after
```

## Known limitations / descoped

- Single-process memory store (no distributed limiter).
- No per-route env tuning of limits.
- `RateLimit` is sent on the SSE response headers only, not per frame.

## Deviations from the spec

- `createRateLimiters` also accepts `setupLimit` (the spec lists `apiLimit, chatLimit, windowMs`).
- The handler is a per-policy factory (`createRateLimitedHandler(policy)`) so the JSON `policy` field is exact.
- The source guard is stricter than the spec: besides literal 503s it also rejects any dynamic `.status(expr)`
  outside `lib/httpErrors.js` (critic note 2). The global error handler in `server.js` therefore uses `sendJsonStatus`.
- `test/health-routes.test.js`'s `deepEqual` for the 503 body was updated to include `retryAfterSeconds`
  (an intended contract change from this spec).
- `Headers` was added to the ESLint Node globals for the tests.

## Shared docs to update

- `gateway-orchestrator/README.md`: section "Rate limits and retry signaling" (policy table, wire example, client guidance) and the error-code table (`RATE_LIMITED`, `BRIDGE_NOT_CONFIGURED`, `CLOUD_PAIRING_NOT_CONFIGURED`, `GATEWAY_NOT_ENROLLED`, `HERMES_RPC_UNAVAILABLE`, `SERVICE_UNAVAILABLE`).
- `docs/OFFICIAL_DOCUMENTATION.md` ("Protocols and security formats"): IETF RateLimit draft, RFC 6585, RFC 9110 Retry-After.
