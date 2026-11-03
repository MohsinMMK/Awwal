# Awwal Gateway Orchestrator

Express gateway and server-side agent bridge layer for Awwal Android.

Responsibilities:

- bearer authentication and trusted-origin enforcement
- account grants, local recovery codes, compatibility setup codes and operator surfaces
- resumable SSE chat streaming (replay by `Last-Event-ID`, idempotent `clientRequestId`) and action routing
- IETF `RateLimit` fields and `Retry-After` on every 429/503
- outbound Standard Webhooks and built-in plugins (owner automation)
- redacted system status and an OpenAPI 3.2.0 document
- capability-gated attachment upload references
- connected-agent registry, native Hermes sessions, dynamic commands, and audit events
- reconnecting Hermes TUI JSON-RPC bridge and optional OpenClaw bridge
- JSON-file persistence with optional Postgres

Android 1.1+ stores a per-phone device token in Android Keystore. The token is scoped to
one Gateway and can be revoked independently. `GATEWAY_API_KEY` remains an operator and
90-day legacy-migration credential; it is never returned by the account setup flow.
Bridge and upstream keys remain server-side.

## Run and Test

```bash
npm install
npm start
npm run lint
npm test
npm audit --omit=dev
```

Runtime: Node.js 26 (Active LTS) or newer with Express 5. Docker images and CI use Node 26.

Default local URL: `http://localhost:3000`.

Operator probes:

- `GET /healthz` reports process liveness.
- `GET /readyz` returns `200` only when storage and every enabled bridge are ready and
  the process is not draining. A `503` carries `Retry-After` (5 s, or 10 s while draining).
- `GET /api/system/status` (`gateway:read`) is a diagnostics read model, not a probe: it always answers `200`
  and reports `ok`, `degraded` or `down` in the body.
- `SIGTERM`/`SIGINT` stop readiness, heartbeat and attachment cleanup, close native
  bridge clients, persist auth state, and drain HTTP connections.

## Android Phone Contract

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| `GET` | `/.well-known/awwal-gateway` | none | Stable Gateway identity and pairing capability |
| `POST` | `/api/setup/exchange` | 60-second signed grant | Create one device credential |
| `POST` | `/api/setup/local-exchange` | five-minute local code | Cloud-independent recovery |
| `POST` | `/api/setup/migrate-device` | operator | Replace a legacy phone key with a device credential |
| `GET` | `/api/setup/discover` | `gateway:read` | Gateway and agent health |
| `POST` | `/api/setup/connect-hermes` | `owner:manage` | Register Hermes through Gateway |
| `GET`/`POST` | `/api/chat/stream` | `chat:write` | Resumable SSE chat stream (`clientRequestId`, `Last-Event-ID`) |
| `GET` | `/api/chat/streams/:streamId` | `chat:write` | Inspect a resumable stream |
| `GET` | `/api/chat/runs/:runId` | `chat:write` | Poll a run status after a dropped stream |
| `POST` | `/api/chat/attachments` | `attachments:write` | Upload capability-gated attachment |
| `DELETE` | `/api/chat/attachments/:attachmentId` | `attachments:write` | Delete upload reference |
| `POST` | `/api/chat/action` | `chat:write` | Route SDUI/runtime action |
| `GET` | `/api/agents` | `agents:read` | List connected agents |
| `GET` | `/api/agents/:agentId/capabilities` | `agents:read` | Agent capabilities |
| `GET` | `/api/agents/:agentId/sessions` | `agents:read` | List native stored sessions |
| `POST` | `/api/agents/:agentId/sessions` | `agents:execute` | Create a native session |
| `POST` | `/api/agents/:agentId/sessions/:sessionId/activate` | `agents:execute` | Activate a stored session |
| `POST` | `/api/agents/:agentId/sessions/:sessionId/rewind` | `agents:execute` | Remove the last exchange (edit / regenerate) |
| `GET` | `/api/agents/:agentId/sessions/:sessionId/messages` | `agents:read` | Page native session history |
| `GET` | `/api/agents/:agentId/commands` | `agents:read` | List the live mobile-safe command catalog |
| `GET` | `/api/agents/:agentId/commands/complete` | `agents:read` | Complete live slash commands |
| `POST` | `/api/agents/:agentId/commands/execute` | `agents:execute` | Execute command |
| `GET` | `/api/devices` | `owner:manage` | List active phones |
| `DELETE` | `/api/devices/:deviceId` | `owner:manage` | Revoke a phone |
| `POST`/`GET` | `/api/vault/pairing-tokens` | `owner:manage` + vault access | Create/list agent pairing tokens |
| `PATCH` | `/api/vault/pairing-tokens/:tokenId` | `owner:manage` + vault access | Update a pairing token label, agent type or capabilities |
| `POST` | `/api/vault/pairing-tokens/:tokenId/regenerate` | `owner:manage` + vault access | Regenerate a pairing token |
| `GET` | `/api/audit/events` | `owner:manage` | Recent audit events |
| `GET` | `/api/system/status` | `gateway:read` | Redacted system status read model (always `200`, `Cache-Control: no-store`) |
| `GET` | `/api/openapi.json` | `gateway:read` | OpenAPI 3.2.0 description of this contract, owner automation and outbound webhooks |

`test/openapi.test.js` checks that every row in this table exists in the OpenAPI document (contract sync).

### Resumable chat streaming

`/api/chat/stream` frames carry `id: <streamId>:<seq>`, and the first write is `retry: <AWWAL_STREAM_RETRY_MS>`.
The response has the headers `Awwal-Stream-Id` and `X-Request-Id`. To resume, re-issue the same request with
`Last-Event-ID`; the gateway replays only the frames after that id and never resubmits the prompt. If replay is not
possible, it answers `204` with `Awwal-Resume-Status: complete | gap | expired | unknown`, and the client reconciles
from `GET /api/chat/runs/:runId` and session history. An optional `clientRequestId` (one per user send, rotated when
the text changes) makes retries idempotent. Replay buffers are memory-only on a single gateway instance. The full
client contract is in [`../docs/gateway-streaming-contract.md`](../docs/gateway-streaming-contract.md).

### Rewind (edit / regenerate)

`POST /api/agents/:agentId/sessions/:sessionId/rewind` also requires a trusted Origin. Its body is
`{turns?: 1, expectedLastUserMessageId, clientRequestId}`. The Hermes bridge removes the last exchange with
`command.dispatch undo` only when the newest user message is still `expectedLastUserMessageId`, and repeats the
cached result for the same `clientRequestId` (10 minutes, 200 entries, memory only). The `200` response is
`{success, sessionId, rewoundTurns: 1, prefill, notice}`. Agents report `runtimeCapabilities.rewind`: `true` for the
native Hermes bridge, `false` for OpenClaw, mock and legacy agents, which answer `501 REWIND_UNSUPPORTED`.

Typed `/undo` is now a dangerous (confirmed) command. Its result type is `prefill`
(`{success:true, type:'prefill', prompt, message, text}`): Android puts `prompt` back in the composer and does not
send it. See [`../docs/native-hermes-integration.md`](../docs/native-hermes-integration.md).

## Error Codes

JSON errors use `{success:false, error, code, requestId?}`. `error` stays a user-safe sentence. The codes added
in this release are:

| Status | `code` | Where |
| --- | --- | --- |
| 400 | `LAST_EVENT_ID_INVALID` | `Last-Event-ID` does not parse |
| 400 | `CLIENT_REQUEST_ID_INVALID` | `clientRequestId` does not match `^[A-Za-z0-9._:-]{8,128}$` |
| 409 | `STREAM_SUBSCRIBERS_EXCEEDED` | More than 3 concurrent readers on one stream |
| 422 | `CLIENT_REQUEST_ID_CONFLICT` | `clientRequestId` reused with a different agent, prompt or attachments (non-retryable) |
| 422 | `PLUGIN_REJECTED` | A gateway plugin blocked the request. Chat streams get `PLUGIN_REJECTED` frames instead. |
| 429 | `RATE_LIMITED` | Any limiter, with `policy` and `retryAfterSeconds` |
| 503 | `BRIDGE_NOT_CONFIGURED` | Bridge route without a bridge key (`Retry-After: 300`) |
| 503 | `CLOUD_PAIRING_NOT_CONFIGURED` | `/api/setup/exchange` without a cloud verifier (`Retry-After: 300`) |
| 503 | `GATEWAY_NOT_ENROLLED` | Setup before enrollment (`Retry-After: 60`) |
| 503 | `HERMES_RPC_UNAVAILABLE` | `connect-hermes` while Hermes RPC is unavailable (`Retry-After: 15`) |
| 503 | `WEBHOOKS_DISABLED` | `/api/webhooks/*` when `AWWAL_WEBHOOKS_ENABLED=false` (`Retry-After: 300`) |
| 503 | `SERVICE_UNAVAILABLE` | Any other computed 503 (`Retry-After` 30 s or forwarded from upstream) |
| 400 | `INVALID_REQUEST`, `INVALID_TURNS` | Rewind body validation |
| 404 | `AGENT_NOT_FOUND`, `SESSION_NOT_FOUND` | Rewind target missing |
| 409 | `SESSION_BUSY`, `TRANSCRIPT_DIVERGED`, `NOTHING_TO_UNDO` | Rewind preconditions |
| 501 | `REWIND_UNSUPPORTED` | Agent has no rewind support |
| 502 | `REWIND_FAILED` | Hermes or transport failure during rewind |
| 503 | `HISTORY_UNAVAILABLE` | Hermes state DB unavailable during rewind (`Retry-After: 15`) |
| 400 / 404 / 409 | `WEBHOOK_*` | Webhook admin API; see [`../docs/gateway-webhooks.md`](../docs/gateway-webhooks.md) |

## Rate Limits and Retry Signaling

| Policy | Mount | Limit / window | Partition |
| --- | --- | --- | --- |
| `api` | every `/api/` route (pre-auth guard) | 120 / 15 min | client IP (IPv6 /56) |
| `setup` | `/api/setup/exchange`, `/api/setup/local-exchange`, `/api/setup/codes`, `/api/setup/codes/:code` | 30 / 15 min | client IP |
| `chat-stream` | `GET`/`POST /api/chat/stream`, after `chat:write` auth | 60 / 1 min | device (or operator) |

- Limiters send IETF draft-8 `RateLimit` and `RateLimit-Policy` fields, one list member per policy (for example
  `RateLimit: "chat-stream"; r=59; t=60`). They do not send `X-RateLimit-*` fields.
- Every `429` and `503` carries `Retry-After` (integer seconds), `Cache-Control: no-store` and a JSON body with
  `code` and `retryAfterSeconds`. Proxied upstream `429`/`503` responses forward the upstream `Retry-After`, or
  default to 30 s.
- CORS exposes `Retry-After`, `RateLimit`, `RateLimit-Policy`, `X-Request-Id`, `Awwal-Stream-Id` and
  `Awwal-Resume-Status`.
- Clients should prefer `Retry-After`, then the `t` parameter of the matching `RateLimit` member, add jitter and
  never retry faster than the hint. Limits are constants (no env tuning) and are listed in
  `/api/system/status` → `rateLimits`.

## Owner Automation (outbound webhooks)

Owners register HTTPS endpoints, and the gateway POSTs [Standard Webhooks](https://www.standardwebhooks.com/) signed
events to them (`webhook-id`, `webhook-timestamp`, `webhook-signature`). The events are `run.completed`,
`run.failed`, `run.cancelled`, `approval.requested`, `device.paired`, `device.revoked`, `agent.status_changed` and
`webhook.test`. Every route requires `owner:manage`, and mutations also require a trusted Origin.

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/webhooks/event-types` | Event catalog |
| `POST`/`GET` | `/api/webhooks/endpoints` | Create (returns the secret **once**) / list endpoints |
| `GET`/`PATCH`/`DELETE` | `/api/webhooks/endpoints/:endpointId` | Read / update description, events, enabled / delete |
| `POST` | `/api/webhooks/endpoints/:endpointId/rotate-secret` | New secret; the previous one keeps signing for 24 h |
| `POST` | `/api/webhooks/endpoints/:endpointId/test` | Send `webhook.test` |
| `GET` | `/api/webhooks/endpoints/:endpointId/deliveries` | Delivery log (newest first, up to 50) |
| `POST` | `/api/webhooks/deliveries/:deliveryId/retry` | One manual retry of a failed delivery |

- Retries use exponential backoff (`0, 5 s, 5 min, 30 min, 2 h, 5 h, 10 h, 14 h` ±10 %) and honor `Retry-After`. A
  `410` disables the endpoint, and 10 exhausted messages in a row auto-disable it.
- Egress is SSRF-guarded. Endpoints must use HTTPS: `AWWAL_WEBHOOK_ALLOW_HTTP=true` allows HTTP outside
  production, and startup fails if it is set in production. Redirects are not followed, and every resolved
  address must be public unless `AWWAL_WEBHOOK_ALLOW_PRIVATE_NETWORKS=true`.
- Endpoints and deliveries persist in the JSON store (version 7) or in Postgres (`migrations/004_webhooks.sql`).
- Receiver verification snippet, wire format and full error codes:
  [`../docs/gateway-webhooks.md`](../docs/gateway-webhooks.md).

## Plugins

`AWWAL_GATEWAY_PLUGINS` enables reviewed built-in plugins by name, in order. Plugins load only from the static
registry in `plugins/index.js`, never from a path or a dynamic `import()`. An unknown, invalid or duplicate name,
or a plugin `setup()` failure, stops startup.

| Plugin | Hooks | Effect |
| --- | --- | --- |
| `secret-redaction` | `beforeAgentRequest` | Removes credential-like strings from chat prompts and slash-command text before they leave the gateway. The phone sees a "Secrets removed before sending" activity row. |
| `run-metrics` | `onStreamFrame`, `onRunCompleted` | Run counts and latency percentiles, shown in `/api/system/status` → `plugins[].metrics` |

`beforeAgentRequest` fails closed (`PLUGIN_REJECTED`) on a throw, a timeout (500 ms) or an invalid return.
Observers are deferred and never block a stream. Contract and authoring guide:
[`../docs/gateway-plugins.md`](../docs/gateway-plugins.md).

## Operator-Only Surface

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/` | Development chat console; authenticated fetch streaming and no third-party scripts |
| `GET` | `/setup` | CSP-isolated setup wizard with server-generated QR codes |
| `GET` | `/admin` | Health/audit console |
| `POST` | `/api/setup/local-codes` | Create a five-minute recovery code |
| `POST` | `/api/setup/codes` | Create a legacy setup code during the compatibility window |
| `GET` | `/api/setup/codes/:code` | Redeem a legacy setup code (Android fallback when `/api/setup/local-exchange` fails) |
| `DELETE` | `/api/agents/:agentId` | Remove a connected agent (operator credential required) |
| `GET` | `/api/setup/mobile-bundle` | Retired; returns `410` and never exposes the operator key |
| `POST` | `/api/agents/claim` | Claim pre-registered agent |
| `GET`/`POST` | `/api/mock-agents/:agentId/...` | Development mock surface |

Do not add operator routes to Android phone contract without explicit product decision.

## Bridges

- Hermes: mounted under `HERMES_BRIDGE_BASE_PATH` (default `/agents/hermes`) when `HERMES_BRIDGE_ENABLED=true`.
- Hermes live mode requires `HERMES_RPC_URL` plus `HERMES_RPC_TOKEN` and uses the official TUI gateway JSON-RPC WebSocket. The token is sent only as the `/api/ws?token=...` query parameter and is never logged or returned to Android.
- The Gateway does not fall back to the Hermes Runs/OpenAI HTTP API or a hard-coded command list. An enabled Hermes bridge without working native RPC fails readiness.
- Phone-visible session IDs are Hermes `stored_session_id` values. The transient live RPC `session_id` stays server-side; legacy phone aliases are bound once and persisted in JSON/Postgres with their source and connection state.
- Chat submits exactly once through `prompt.submit`. After an acknowledged or uncertain post-send disconnect, the Gateway resumes/polls the same stored session and never resubmits the prompt.
- Commands come from `commands.catalog` and `complete.slash`; execution follows `slash.exec` then `command.dispatch` for skills, extensions, and structured sends. Terminal-only commands are hidden and risky commands are marked.
- OpenClaw: mounted under `OPENCLAW_BRIDGE_BASE_PATH` (default `/agents/openclaw`) when `OPENCLAW_BRIDGE_ENABLED=true`.
- OpenClaw keeps its loopback OpenAI-compatible upstream at `127.0.0.1:18789`.
- Never expose bridge/upstream credentials to Android responses, logs, QR payloads, or committed files.

## Environment

| Variable | Purpose |
| --- | --- |
| `NODE_ENV` | development/staging/production; staging and production disable mock/seed defaults |
| `PORT` | HTTP port, default `3000` |
| `GATEWAY_API_KEY` | Operator/recovery credential; legacy phone access only while compatibility is enabled |
| `AWWAL_GATEWAY_ID` | Stable UUID generated during VPS enrollment |
| `AWWAL_OWNER_ACCOUNT_ID` | Owning Cloud account UUID |
| `AWWAL_CONTROL_PLANE_ISSUER` | Exact Awwal Cloud JWT issuer |
| `AWWAL_CONTROL_PLANE_JWKS_URL` | Cloud signing-key endpoint |
| `AWWAL_CONTROL_PLANE_JWKS_PATH` | Installer-pinned JWKS fallback |
| `AWWAL_GATEWAY_PRIVATE_KEY_PATH` | Gateway Ed25519 identity private key |
| `AWWAL_HEARTBEAT_URL` | Minimal signed status endpoint |
| `AWWAL_HEARTBEAT_INTERVAL_MS` | Heartbeat interval, default `300000` (minimum `60000`) |
| `AWWAL_GATEWAY_VERSION` | Version string reported in heartbeats, default `unknown` |
| `AWWAL_ENABLE_LEGACY_PHONE_AUTH` | Compatibility switch; operator use remains available when `false` |
| `PUBLIC_GATEWAY_BASE_URL` | Canonical HTTPS base URL |
| `AWWAL_ANDROID_APP_CERT_SHA256` | Awwal release signing SHA-256 fingerprint served from `/.well-known/assetlinks.json`; defaults to the current production signer and must change on signing-key rotation |
| `TRUST_PROXY` | Trust headers from the production reverse proxy (Caddy on Khanect) |
| `AWWAL_GATEWAY_DATA_FILE` | JSON store path |
| `DATABASE_URL` | Optional Postgres store |
| `TLS_KEY_PATH` / `TLS_CERT_PATH` | Optional built-in TLS |
| `HERMES_ALLOWED_ORIGINS` | Production CORS allowlist |
| `HERMES_BRIDGE_ENABLED` | Enable Hermes bridge |
| `HERMES_BRIDGE_KEY` | Gateway-to-Hermes bridge authentication |
| `HERMES_BRIDGE_BASE_PATH` | Public Hermes bridge path |
| `HERMES_RPC_URL` | Native Hermes TUI gateway WebSocket, normally `ws://127.0.0.1:9119/api/ws` in the pinned netns anchor shared by Gateway and the single supervised Hermes container |
| `HERMES_RPC_TOKEN` | Hermes dashboard session token used only as the WebSocket `token` query parameter |
| `HERMES_REQUEST_TIMEOUT_MS` | Upstream timeout, default `15000`; inbound request bodies get at least 120 seconds |
| `AWWAL_ATTACHMENT_MAX_BYTES` | Upload cap, default `10485760` |
| `AWWAL_ATTACHMENT_TTL_MS` | Upload reference TTL, default `900000` |
| `AWWAL_ATTACHMENT_MIME_ALLOWLIST` | Accepted MIME types |
| `OPENCLAW_BRIDGE_ENABLED` | Enable OpenClaw bridge |
| `OPENCLAW_BRIDGE_KEY` | Gateway-to-OpenClaw bridge authentication |
| `OPENCLAW_UPSTREAM_URL` | OpenClaw upstream URL |
| `OPENCLAW_UPSTREAM_KEY` | OpenClaw upstream key |
| `OPENCLAW_BRIDGE_BASE_PATH` | Public OpenClaw bridge path |
| `ENABLE_MOCK_AGENTS` | Development mock agents |
| `ENABLE_DEV_SEED` | Development agent seed |
| `ENABLE_BRIDGE_SEED` | Auto-register bridge agents on first boot |
| `AWWAL_STREAM_RETRY_MS` | SSE `retry:` value, default `3000` (minimum `1000`) |
| `AWWAL_STREAM_REPLAY_MAX_FRAMES` | Replay frames kept per stream, default `4000` |
| `AWWAL_STREAM_REPLAY_MAX_BYTES` | Replay bytes kept per stream, default `1048576` |
| `AWWAL_STREAM_REPLAY_TOTAL_BYTES` | Global replay budget, default `33554432` |
| `AWWAL_STREAM_RETENTION_MS` | How long a finished stream stays resumable, default `300000` |
| `AWWAL_STREAM_DETACH_GRACE_MS` | How long a stream with no reader keeps consuming the agent, default `120000` |
| `AWWAL_STREAM_MAX_RUNS` | Retained runs before terminal ones are evicted, default `200` |
| `AWWAL_GATEWAY_PLUGINS` | Comma list of built-in plugins (`secret-redaction`, `run-metrics`), default empty |
| `AWWAL_WEBHOOKS_ENABLED` | Outbound webhooks, default `true`; `false` makes `/api/webhooks/*` answer `503` |
| `AWWAL_WEBHOOK_TIMEOUT_MS` | Delivery timeout, default `15000` (1000–30000) |
| `AWWAL_WEBHOOK_MAX_ENDPOINTS` | Endpoint limit, default `20` |
| `AWWAL_WEBHOOK_MAX_ATTEMPTS` | Attempts per delivery, default `8` |
| `AWWAL_WEBHOOK_ALLOW_PRIVATE_NETWORKS` | Allow private/loopback receiver addresses, default `false` |
| `AWWAL_WEBHOOK_ALLOW_HTTP` | Allow `http://` receivers, default `false`; refused in production |

`PUBLIC_GATEWAY_BASE_URL` also sets the OpenAPI `servers` URL and `/api/system/status` → `gateway.publicBaseUrl`.
`.env.production.example`, `.env.staging.example` and `../deploy/khanect/gateway.env.example` list the new
variables with these defaults. The replay bounds are commented out.

## Production

Current public gateway: `https://awwal.khanect.com`.

Deployment and phone pairing: [`../deploy/khanect/ANDROID_CONNECT.md`](../deploy/khanect/ANDROID_CONNECT.md).

Smoke:

```bash
curl -s https://awwal.khanect.com/
curl -s https://awwal.khanect.com/healthz
curl -s https://awwal.khanect.com/readyz
ssh khanect-vps 'sudo khanect doctor'
```

## October 2026 review status

Public Gateway and Cloud access remain retired (HTTP 410) by operator direction. Current source changes are verified locally and in CI; they do not restore or deploy those services. See [`docs/history/codebase-review-2026-10-09.md`](../docs/history/codebase-review-2026-10-09.md) for scope, exact verification commands, and limitations.
