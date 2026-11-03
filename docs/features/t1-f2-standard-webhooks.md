# T1-F2 — Outbound webhooks (Standard Webhooks)

## What it does (user-facing)

An owner registers HTTPS endpoints and the gateway POSTs signed JSON events to them: `run.completed`, `run.failed`,
`run.cancelled`, `approval.requested`, `device.paired`, `device.revoked`, `agent.status_changed` and `webhook.test`.
Receivers verify them with any Standard Webhooks library. Deliveries retry with exponential backoff, are logged per endpoint,
and the secret is shown exactly once (at creation or rotation). The full operator/receiver guide (events, wire format, a Node
verification snippet, admin API, SSRF rules, configuration) is [`docs/gateway-webhooks.md`](../gateway-webhooks.md).

## How it works

- `lib/gatewayEvents.js` (created in F1) — the in-process bus. Producers: `streamRuns` (`run.finished`, `approval.requested`),
  `recordAuditEvent` in `lib/sharedState.js` (`audit`, with already-redacted details), and `lib/bridgeStatus.js`
  (`agent.status_changed`, emitted by `adapters/hermesBridge.js` only on RPC `connected`/`disconnected` transitions).
  `setup/mobileSetupRoutes.js` `connect-hermes` now records `agent.connected` with `source:"setup"`.
- `lib/webhooks/eventTypes.js` — frozen catalog, `validateEventFilter` (known types or `["*"]`, 1–16), `eventMatches`,
  `runFinishedToWebhookEvent` and the explicit `auditToWebhookEvent` table (critic note 5): `device.paired`→`device.paired{method}`,
  `device.migrated`→`device.paired{method:"migration"}`, `device.revoked`→`device.revoked`, `agent.connected`→`agent.status_changed{connected, registry|setup}`,
  `agent.deleted`→`{removed, registry}`, `agent.claimed`→`{connected, registry}`; everything else emits nothing.
- `lib/webhooks/sources.js` — subscribes the dispatcher to those bus events and defers each enqueue with `setImmediate`.
- `lib/webhooks/signing.js` — `generateSecret()` (`whsec_` + base64 of 32 random bytes), `decodeSecret`, `signatureFor`,
  `signatureHeader` (space-separated entries), `newMessageId()` (`msg_` + base64url of 16 bytes).
- `lib/webhooks/egress.js` — `validateWebhookUrl`, `isBlockedAddress` (`net.BlockList`), `createGuardedLookup` (resolves all
  addresses with `dns.lookup(…, {all:true})`, rejects if any is blocked, supports the `all:true` callback shape Node's
  happy-eyeballs connect path uses), and `deliver()` (`http(s).request` with `agent:false`, the guarded `lookup`, no redirects,
  total timeout, ≤ 4 KiB response read, classified errors `DNS_BLOCKED|TIMEOUT|CONNECTION|TLS`).
- `lib/webhooks/dispatcher.js` — `createWebhookDispatcher({db, persist, now, deliver, config, gatewayId, random, recordAudit})` with
  `start`, `stop`, `enqueue`, `sendTest`, `retryDelivery`, endpoint CRUD/rotation, `listDeliveries` and `summary`.
  One body and one `msg_` id per event shared by all endpoints; schedule `[0, 5 s, 5 min, 30 min, 2 h, 5 h, 10 h, 14 h]` ±10 %;
  `Retry-After` raises the delay on 429/502/503/504 (cap 24 h); 410 disables (`gone`); 10 exhausted messages auto-disable
  (`consecutive_failures`, audit `webhook.endpoint.disabled`); 4 in flight overall, 1 per endpoint; a single unref'd timer to the next due
  delivery; re-signed per attempt with a fresh timestamp, dual-signed during the 24 h rotation overlap; log bounded to 500 (terminal first);
  bodies cleared on success; debounced persistence (≤ 1/s); `start()` turns `delivering` into `pending`; `stop()` waits ≤ 5 s then persists.
  A result for an endpoint deleted mid-flight is discarded.
- `routes/webhooks.js` — the owner:manage API (table in the guide). Every route: `Cache-Control: no-store` → `requireOwnerAuth`
  (mutations also `requireTrustedOrigin`) → disabled guard (`503 WEBHOOKS_DISABLED`, `Retry-After: 300`). Mutations record
  `webhook.endpoint.created|updated|deleted|rotated` audit events with ids only (no URL, no secret).
- `config.js` — `webhooks: { enabled, timeoutMs, maxEndpoints, maxAttempts, allowPrivateNetworks, allowHttp }`;
  `validateRuntimeConfig` throws when `allowHttp` is set in production.
- Persistence — `lib/sharedState.js` adds `db.webhookEndpoints` (Map) and `db.webhookDeliveries` (array) to load/persist;
  `store/webhookRecords.js` holds the shared serializers; `store/fileStore.js` writes version 7 (v6 files load with empty arrays,
  mode 0600); `store/postgresStore.js` creates/loads/upserts `webhook_endpoints` and `webhook_deliveries` inside the existing
  transaction; `migrations/004_webhooks.sql` mirrors the DDL incl. the `(endpoint_id, created_at DESC)` index.
- `server.js` — creates the dispatcher, registers the routes, connects the sources and starts it after the store loads (only when
  enabled), and stops it on shutdown.

## Official references used

- https://www.standardwebhooks.com/ and https://github.com/standard-webhooks/standard-webhooks/blob/main/spec/standard-webhooks.md
- https://github.com/standard-webhooks/standard-webhooks/blob/main/libraries/javascript/src/index.ts (secret decoding, `sign()`)
- https://raw.githubusercontent.com/standard-webhooks/standard-webhooks/main/libraries/javascript/src/webhook.test.ts (known-answer vector)
- https://cheatsheetseries.owasp.org/cheatsheets/Server_Side_Request_Forgery_Prevention_Cheat_Sheet.html
- https://nodejs.org/docs/latest-v26.x/api/net.html (`net.BlockList`), https://nodejs.org/docs/latest-v26.x/api/http.html (`lookup`, `agent`, `signal`),
  https://nodejs.org/docs/latest-v26.x/api/dns.html (`dns.lookup` `all:true`), https://nodejs.org/docs/latest-v26.x/api/crypto.html
- https://hermes-agent.nousresearch.com/docs/user-guide/features/hooks (Hermes' own outbound hooks are separate)

## Configuration

`AWWAL_WEBHOOKS_ENABLED` (true), `AWWAL_WEBHOOK_TIMEOUT_MS` (15000, 1000–30000), `AWWAL_WEBHOOK_MAX_ENDPOINTS` (20),
`AWWAL_WEBHOOK_MAX_ATTEMPTS` (8), `AWWAL_WEBHOOK_ALLOW_PRIVATE_NETWORKS` (false), `AWWAL_WEBHOOK_ALLOW_HTTP` (false; refused in production).
Added with safe defaults to `.env.production.example`, `.env.staging.example` and `deploy/khanect/gateway.env.example`.

## Tests

- `test/webhooks-signing.test.js` — the official known-answer vector (`v1,g0hM9SsE+OTPJTGt/tmIKtSyZlE3uFJELVlNIOLJ1OE=`), 32-byte secrets,
  dual signatures (both verify), tampered body / stale timestamp rejected by a test-local `timingSafeEqual` reference verifier.
- `test/webhooks-egress.test.js` — URL validation (http in prod mode, userinfo, fragment, localhost, metadata/internal hosts, private IP
  literals, length); guarded lookup rejects `127.0.0.1`, `10.1.2.3`, `169.254.169.254`, `::1`, `fd00::1`, `::ffff:10.0.0.1`, CGNAT, benchmark,
  link-local, multicast and any mixed set; allows public addresses (single and `all:true`); `allowPrivate`; real `deliver()` against a local
  server: headers, redirect not followed, 4 KiB read, `Retry-After`, and `DNS_BLOCKED` / `TIMEOUT` / `CONNECTION` classification.
- `test/webhooks-dispatcher.test.js` (`mock.timers` + injected `deliver`) — fan-out to matching enabled endpoints with one shared id; same
  `webhook-id` across retries with fresh timestamps and the exact schedule; `Retry-After` honored; 410 disables and fails pending; 3xx retried;
  auto-disable after 10 failed messages; `stop()` persists and a restart resumes (`delivering` → `pending`); log bounded to 500; body pruned on
  success; endpoint deleted mid-flight discards the result; manual retry; rotation dual signature; public shapes never carry secrets or bodies.
- `test/webhooks-events.test.js` — filter validation, the audit mapping table, `run.finished` mapping, deferred sources, and the file store v7
  round trip (0600, bodies only while retryable, v6 file loads empty).
- `test/webhooks-routes.test.js` (spawned gateway with private networks + http allowed and a local receiver) — 401 without token, 403 for a
  disallowed Origin, validation errors, secret returned once and never in reads (deep scan), test event verifies with the returned secret,
  delivery log + 409 retry of a succeeded delivery, rotation sends two valid signatures, a `hi` chat produces `run.completed`, local-exchange
  pairing produces `device.paired`, URL immutability, delete; in-process: a device token without `owner:manage` gets 403 and disabled webhooks
  answer 503 with `Retry-After: 300`.
- `test/postgres-device-store.test.js` — extended round trip of endpoints and deliveries (skipped without `TEST_GATEWAY_DATABASE_URL`; CI runs it).
- `test/config.test.js` — `AWWAL_WEBHOOK_ALLOW_HTTP` refused in production.

## Manual verification

1. On a staging gateway: `curl -X POST -H "Authorization: Bearer $OWNER" -H 'Content-Type: application/json' -d '{"url":"https://webhook.site/<id>","events":["*"]}' https://gateway/api/webhooks/endpoints` — note the `secret`.
2. `POST /api/webhooks/endpoints/<id>/test` and check the receiver got `webhook-id/-timestamp/-signature`; verify with the snippet in the guide.
3. Send a chat from the phone and check `run.completed`; revoke a test phone and check `device.revoked`.
4. Register `https://localhost/x` → `400 WEBHOOK_URL_INVALID`; register a hostname that resolves to 10.x → deliveries fail with `DNS_BLOCKED`.
5. Restart the gateway while the receiver returns 500 and confirm the retry still happens on schedule (`GET …/deliveries`).

## Known limitations / descoped

Asymmetric `v1a` signatures, customer-supplied secrets, egress through a filtering proxy, an Android management UI (no track owns it this round;
see critic note 8), and email notification on auto-disable. Single process: in-flight state is not shared across replicas. After a Postgres
restore, `payloadBytes` of already-succeeded deliveries reads 0 (the table has no column for it and their body is pruned).

## Deviations from the spec

- Extra error codes: `WEBHOOK_URL_IMMUTABLE` (PATCH with `url`), `WEBHOOK_DESCRIPTION_INVALID`, `WEBHOOK_ENABLED_INVALID`,
  `WEBHOOK_ENDPOINT_NOT_FOUND`, `WEBHOOK_DELIVERY_NOT_FOUND`, and `409 WEBHOOK_ENDPOINT_DISABLED` for a test event to a disabled endpoint.
- `["*"]` matches every catalog type except `webhook.test` (that type is only produced by the test route).
- `legacy_setup_code` pairings (`/api/setup/codes/:code`) are reported as `device.paired{method:"local_recovery"}` to keep the documented enum.
- The block list is a superset of the spec's (adds 169.254/16, 192.0.0/24, 240/4, `::`, 255.255.255.255).
- For `all:true` lookups the guarded lookup returns every validated address (all are checked public) so Node's happy-eyeballs path works;
  single lookups return the first validated address as specified.
- Bridge connection state lives in `lib/bridgeStatus.js` (memory only) rather than rewriting the persisted agent record, so a transient RPC
  drop never changes what `/api/agents` reports. Disconnect after a close is `disconnected`; otherwise `reconnecting` (the client retries).
- PATCH `enabled:false` sets `disabledReason:"manual"`; re-enabling clears it and `consecutiveFailures`.
- Manual retry of a failed delivery performs exactly one extra attempt.

## Shared docs to update

- `gateway-orchestrator/README.md`: new "Owner automation" table for `/api/webhooks/*`, the env vars above, the receiver verification snippet, link
  `docs/gateway-webhooks.md`, and the new error codes.
- `agents.md` Gateway Invariants: "Owner automation `/api/webhooks/*` requires `owner:manage`".
- `docs/OFFICIAL_DOCUMENTATION.md`: Standard Webhooks spec + reference library, OWASP SSRF cheat sheet, `node:net` BlockList, `node:dns`, `node:http` request options.
