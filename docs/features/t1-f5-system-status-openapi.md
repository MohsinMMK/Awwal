# T1-F5 — System status endpoint and OpenAPI 3.2 document

## What it does (user-facing)

- `GET /api/system/status` gives owner/diagnostics screens (Android track T5) one "System" view: gateway version and
  uptime, store health, each bridge and agent with health and latency, stream and webhook counters, loaded plugins and
  rate-limit policies. It always answers `200` (even when degraded) with `Cache-Control: no-store`.
- `GET /api/openapi.json` returns an accurate, machine-readable OpenAPI **3.2.0** description of the phone contract,
  owner automation (webhooks), diagnostics and health routes, including the outbound webhooks.

Both require scope `gateway:read`. `/healthz` and `/readyz` remain the orchestration probes; status is a read model, not a probe.

## How it works

- `lib/hermesRpcHealth.js` — `probeHermesRpcHealth(bridge, {timeoutMs, force})` → `{ready, latencyMs, checkedAt, cached, errorCode}`
  (`RPC_TIMEOUT` when the client times out, otherwise `RPC_UNAVAILABLE`; `NOT_CONFIGURED` without URL/token). It keeps the
  single-flight map and the 5 s cache and reports `cached:true` when served from cache. `probeHermesRpcReady` is now a thin `.ready` wrapper.
- `lib/healthRoutes.js` — exports `probeBridgeDetail(name, bridge, deps)` with the same detail shape (`healthy` instead of `ready`;
  `null` for a disabled bridge). OpenClaw: `fetch ${upstream}/health` bounded by `AbortSignal.timeout(3000)`; non-2xx →
  `UPSTREAM_UNHEALTHY`, a throw → `UPSTREAM_UNREACHABLE`. `/readyz` uses it internally; its boolean `checks` are unchanged.
- `lib/systemStatus.js` — `buildSystemStatus({config, getStore, isDraining, startedAt, probes, streamRuns, webhooks, pluginHost, rateLimitPolicies, db, bridgeStatus, packageVersion, now})`.
  Probes run in parallel; the store check and each bridge probe are bounded (3 s, plus a 250 ms hard deadline that maps to
  `RPC_TIMEOUT`/`UPSTREAM_UNREACHABLE` with `latencyMs` = timeout). Every field is copied explicitly ("redaction by construction").
  - `status`: `down` if the store is unhealthy; `degraded` if draining, an enabled bridge is unhealthy, or a webhook endpoint was
    auto-disabled for `consecutive_failures`; else `ok`.
  - `agents[].source`: `mock` (dev mock endpoint), `bridge` (agent id + endpoint matches an enabled bridge base path) or `external`.
    `agents[].status` is the registry status, overridden for bridge agents by the live Hermes RPC state from `lib/bridgeStatus.js` (F2).
- `lib/openapi.js` — `buildOpenApiDocument({serverUrl, gatewayVersion})`, a static object: `openapi: "3.2.0"`, `info.version`
  `2026-07-15` (same dated API version as `/.well-known/awwal-gateway`), `security: [{bearerAuth: []}]` with an `http`/`bearer`
  scheme, `x-awwal-scope` on every operation (specification extension; bearer has no scope model), components (`AgentFrame` oneOf
  TEXT/THOUGHT/UI/ACTION with the normalizer's required payload fields, the OAS 3.2 generic `SseEvent`, request/response schemas,
  `RateLimit`/`RateLimit-Policy`/`Retry-After`/`Awwal-Stream-Id`/`Awwal-Resume-Status`/`X-Request-Id` headers, the `LastEventId`
  header parameter, and `RateLimited`/`ServiceUnavailable` responses with a required `Retry-After`), every README phone-contract
  route plus `/api/chat/streams/{streamId}`, `/api/system/status`, `/api/openapi.json`, `/api/webhooks/**`, `/.well-known/awwal-gateway`,
  `/healthz` and `/readyz`. `/api/chat/stream` documents `200 text/event-stream` with `itemSchema` (`SseEvent` whose `data` is
  `contentMediaType: application/json` + `contentSchema: AgentFrame`), `204` with `Awwal-Resume-Status`, `400`, `409`, `422` and `429`.
  The root `webhooks` field documents the 8 outbound events with the `webhook-id/-timestamp/-signature` headers and per-type bodies.
  Operator-only and mock routes are excluded.
- `routes/system.js` — `registerSystemRoutes(app, deps)`; the OpenAPI document is built once per process and served with
  `Content-Type: application/json`, `Cache-Control: no-cache`, and `servers: [{url: PUBLIC_GATEWAY_BASE_URL || request origin}]`.
- `server.js` — records `startedAt` at boot and wires the routes with `isDraining`, the bridge detail probe, `streamRuns`,
  the webhook dispatcher, the plugin host, `rateLimitPolicies` and `getBridgeStatus`.

### Response example

See the frozen contract in the T1 spec §5.2; abbreviated:

```json
{ "status": "ok", "checkedAt": "2026-11-03T10:30:00.000Z",
  "gateway": { "gatewayId": "…", "version": "1.2.0", "packageVersion": "1.0.0", "apiVersion": "2026-07-15", "nodeVersion": "v26.13.0",
               "environment": "production", "startedAt": "ISO", "uptimeSeconds": 86400, "draining": false, "publicBaseUrl": "https://awwal.khanect.com" },
  "store": { "kind": "file", "healthy": true, "latencyMs": 2 },
  "bridges": [ { "id": "hermes", "type": "hermes", "enabled": true, "basePath": "/agents/hermes", "transport": "native-rpc",
                 "healthy": true, "latencyMs": 38, "checkedAt": "ISO", "cached": false, "errorCode": null } ],
  "agents": [ { "agentId": "hermes", "name": "Hermes", "type": "hermes", "status": "connected", "source": "bridge", "capabilities": ["chat"] } ],
  "streams": { "active": 1, "detached": 0, "retained": 4, "bufferedBytes": 18234, "limits": { "retryMs": 3000, "…": "…" } },
  "webhooks": { "enabled": true, "endpoints": 2, "enabledEndpoints": 1, "pendingDeliveries": 0, "failedDeliveries24h": 1, "lastDeliveryAt": null },
  "plugins": [ { "name": "secret-redaction", "version": "1.0.0", "hooks": ["beforeAgentRequest"], "status": "loaded",
                 "stats": { "invocations": 12, "errors": 0, "lastErrorAt": null }, "metrics": { "redactedMessages": 1, "redactedValues": 1, "byKind": { "github_token": 1 } } } ],
  "rateLimits": [ { "name": "api", "limit": 120, "windowSeconds": 900, "partition": "ip" } ],
  "devices": { "active": 2 } }
```

Nullability (critic note 3): `gateway.publicBaseUrl` is `""` when unset (never `null`); `plugins[].metrics` is `null` when a
plugin's `status()` throws or exceeds 4 KiB.

## Official references used

- https://spec.openapis.org/oas/v3.2.0.html (§4.14 media types / `itemSchema` for `text/event-stream`, the generic SSE Event schema,
  root `webhooks`, `http`/`bearer` security scheme, specification extensions)
- https://spec.openapis.org/oas/v3.1.1.html (baseline; no SSE item modeling, hence 3.2)
- https://expressjs.com/en/advanced/healthcheck-graceful-shutdown.html (probes stay separate from status)
- https://nodejs.org/docs/latest-v26.x/api/process.html (`process.version`; uptime is computed from the recorded start time)

## Configuration

No new variables. `PUBLIC_GATEWAY_BASE_URL` (existing) sets the OpenAPI `servers` URL and `gateway.publicBaseUrl`.

## Tests

- `test/system-status.test.js` — `buildSystemStatus` with fakes: full ok shape (exact `gateway` object, bridge entries, agent sources,
  streams, webhooks, plugins, rate limits, active devices), degraded (unhealthy enabled bridge with `RPC_TIMEOUT` latency, draining,
  auto-disabled webhook) and down (store throws), disabled bridges ignored, `publicBaseUrl:""`, `metrics:null`, webhooks disabled → zero
  counts, live bridge status override, a hanging probe bounded and reported as a timeout, `probeBridgeDetail` mappings
  (`UPSTREAM_UNHEALTHY`, `UPSTREAM_UNREACHABLE`, `NOT_CONFIGURED`, cached Hermes detail), 403 for a device without `gateway:read`
  (status and OpenAPI). A spawned gateway with `GATEWAY_API_KEY`, `HERMES_BRIDGE_KEY`, `HERMES_RPC_TOKEN` and a created webhook secret: 401
  without token, `degraded` with `RPC_UNAVAILABLE` (local closed port), plugins listed with metrics, the second call reports `cached:true`, and a
  deep scan finds none of the secret values, RPC URL, webhook URL or data-file path, and no key matching `/(secret|token|password|apiKey|api_key)/i`.
  The same gateway serves `/api/openapi.json` with `servers` = the request origin.
- `test/openapi.test.js` — `openapi === "3.2.0"`, required components present, every `$ref` resolves (local JSON-pointer resolver), unique
  `operationId`s, `x-awwal-scope` + responses on every operation, every 429/503 requires `Retry-After` and every `/api/` operation documents 429,
  **contract sync** with the README "Android Phone Contract" table (`:param` → `{param}`, `GET`/`POST` split), operator/mock routes excluded,
  `webhooks` keys equal `lib/webhooks/eventTypes.js` with the three Standard Webhooks headers, `/api/chat/stream` uses `itemSchema` and documents
  204/400/409/422/429 plus `Last-Event-ID`, and the route serves the document.
- `test/hermes-rpc-health.test.js` and `test/health-routes.test.js` — extended for the detail probes (latency, cached flag, error codes,
  OpenClaw detail in `/readyz`); existing assertions unchanged.
- `test/stream-resumption.test.js` — the plugin-enabled gateway lists both plugins with metrics in status (F3 acceptance).

## Manual verification

```bash
curl -s -H "Authorization: Bearer $AWD" https://gateway.example/api/system/status | jq '{status, gateway: .gateway.version, bridges: [.bridges[] | {id, healthy, errorCode, cached}]}'
curl -s -H "Authorization: Bearer $AWD" https://gateway.example/api/openapi.json | jq '.openapi, (.paths | keys | length)'
```

Stop Hermes and repeat the first call: `status` becomes `degraded` and the Hermes bridge shows `RPC_UNAVAILABLE` (or `RPC_TIMEOUT`).
Paste the OpenAPI document into an OAS 3.2-aware viewer to inspect it.

## Known limitations / descoped

- No validation against the official OAS 3.2 JSON Schema (needs a 2020-12 validator dependency); structural tests are used instead.
- No Swagger UI page, no historical metrics/time series.
- OAS 3.2 tooling support is still maturing; the document only relies on `itemSchema` beyond 3.1.

## Deviations from the spec

- `gateway.uptimeSeconds` is computed from the recorded `startedAt` instead of `process.uptime()` (equivalent, and testable with an injected clock).
- `buildSystemStatus` also takes `bridgeStatus` (live RPC state) and `packageVersion`; `probeBridgeDetail` accepts an injected boolean
  `hermesRpcProbe` (kept for `/readyz` and its existing tests) or the detail probe.
- The spawned-server check for `/api/openapi.json` lives in `test/system-status.test.js` (one spawned gateway); `test/openapi.test.js`
  serves the route in-process.
- `plugins[]` in status omits the plugin `description` to match the frozen §5.2 shape exactly.
- Extra component schemas (`TextFrame`, `ThoughtFrame`, `UiFrame`, `ActionFrame`, `WellKnownGateway`, `DeviceCredential`, `Device`,
  `Attachment`, `PairingToken`, `AuditEvent`, `WebhookEventType`, `WebhookEndpointWithSecret`, `WebhookRunData`, per-type webhook event schemas)
  are added for completeness. Webhook operations carry `x-awwal-scope: "receiver"`.
- Proxied agent responses (sessions, history, commands, run status) are modeled as open objects because their shape is owned by the agent.
- Final integration: `PATCH /api/vault/pairing-tokens/{tokenId}` and `POST /api/vault/pairing-tokens/{tokenId}/regenerate` are documented
  too, although the README phone table does not list them, because the Android vault screen (`StreamProcessor`) calls both with an
  `owner:manage` device token. `test/openapi.test.js` (contract sync) asserts they are present. `POST /api/vault/revoke`,
  `POST /api/agents/connect` and `/.well-known/assetlinks.json` stay out: the phone never calls them through the device API.

## Shared docs to update

- `gateway-orchestrator/README.md`: add `GET /api/system/status` and `GET /api/openapi.json` (`gateway:read`) and
  `GET /api/chat/streams/:streamId` (`chat:write`) to the phone contract table (the OpenAPI contract-sync test will then also enforce them).
  Also add `PATCH /api/vault/pairing-tokens/:tokenId` and `POST /api/vault/pairing-tokens/:tokenId/regenerate` (`owner:manage` + vault access),
  which the Android app already calls.
- `agents.md` Gateway Invariants: add `/api/system` to the phone contract list.
- `docs/OFFICIAL_DOCUMENTATION.md`: OpenAPI 3.2.0 (and 3.1.1 baseline), `node:process`.
