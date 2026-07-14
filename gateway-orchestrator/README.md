# Awwal Gateway Orchestrator

Express gateway and server-side agent bridge layer for Awwal Android.

Responsibilities:

- bearer authentication and trusted-origin enforcement
- setup codes, mobile pairing bundle, operator setup/admin surfaces
- SSE chat streaming and action routing
- capability-gated attachment upload references
- connected-agent registry, sessions, commands, and audit events
- Hermes bridge and optional OpenClaw bridge
- JSON-file persistence with optional Postgres

Android stores only `GATEWAY_API_KEY`. Bridge and upstream keys remain server-side.

## Run and Test

```bash
npm install
npm start
npm test
```

Default local URL: `http://localhost:3000`.

Operator probes:

- `GET /healthz` reports process liveness.
- `GET /readyz` returns `200` only when storage and every enabled bridge are ready.

## Android Phone Contract

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| `GET` | `/api/setup/discover` | Bearer gateway key | Gateway and agent health |
| `POST` | `/api/setup/codes` | Bearer gateway key | Create 15-minute setup code |
| `GET` | `/api/setup/codes/:code` | none | Redeem setup code |
| `POST` | `/api/setup/connect-hermes` | Bearer gateway key | Register Hermes through gateway |
| `GET`/`POST` | `/api/chat/stream` | Bearer gateway key | SSE chat stream |
| `POST` | `/api/chat/attachments` | Bearer gateway key | Upload capability-gated attachment |
| `DELETE` | `/api/chat/attachments/:attachmentId` | Bearer gateway key | Delete upload reference |
| `POST` | `/api/chat/action` | Bearer gateway key | Route SDUI/runtime action |
| `GET` | `/api/agents` | Bearer gateway key | List connected agents |
| `POST` | `/api/agents/connect` | Bearer key + trusted origin | Register non-Hermes agent |
| `DELETE` | `/api/agents/:agentId` | Bearer key + trusted origin | Disconnect agent |
| `GET` | `/api/agents/:agentId/commands` | Bearer gateway key | List commands |
| `POST` | `/api/agents/:agentId/commands/execute` | Bearer key + trusted origin | Execute command |
| `POST`/`GET` | `/api/vault/pairing-tokens` | Bearer key + vault access | Create/list pairing tokens |
| `PATCH` | `/api/vault/pairing-tokens/:tokenId` | Bearer key + vault access | Update pairing token |
| `POST` | `/api/vault/pairing-tokens/:tokenId/regenerate` | Bearer key + vault access | Rotate pairing secret |
| `POST` | `/api/vault/revoke` | Bearer key + vault access | Revoke token |
| `GET` | `/api/audit/events` | Bearer gateway key | Recent audit events |

## Operator-Only Surface

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/` | Landing page |
| `GET` | `/setup` | Setup wizard |
| `GET` | `/admin` | Health/audit console |
| `GET` | `/api/setup/mobile-bundle` | Gateway URL, key, and setup deep link |
| `POST` | `/api/agents/claim` | Claim pre-registered agent |
| `GET` | `/api/agents/:agentId/sessions` | Agent sessions |
| `GET` | `/api/agents/:agentId/capabilities` | Agent capabilities |
| `GET`/`POST` | `/api/mock-agents/:agentId/...` | Development mock surface |

Do not add operator routes to Android phone contract without explicit product decision.

## Bridges

- Hermes: mounted under `HERMES_BRIDGE_BASE_PATH` (default `/agents/hermes`) when `HERMES_BRIDGE_ENABLED=true`.
- OpenClaw: mounted under `OPENCLAW_BRIDGE_BASE_PATH` (default `/agents/openclaw`) when `OPENCLAW_BRIDGE_ENABLED=true`.
- Default upstreams are loopback Hermes `127.0.0.1:8642` and OpenClaw `127.0.0.1:18789`.
- Never expose bridge/upstream credentials to Android responses, logs, QR payloads, or committed files.

## Environment

| Variable | Purpose |
| --- | --- |
| `NODE_ENV` | development/staging/production; staging and production disable mock/seed defaults |
| `PORT` | HTTP port, default `3000` |
| `GATEWAY_API_KEY` | Android/operator API authentication |
| `PUBLIC_GATEWAY_BASE_URL` | Canonical HTTPS base URL |
| `TRUST_PROXY` | Trust headers from the production reverse proxy (Caddy on Khanect) |
| `AWWAL_GATEWAY_DATA_FILE` | JSON store path |
| `DATABASE_URL` | Optional Postgres store |
| `TLS_KEY_PATH` / `TLS_CERT_PATH` | Optional built-in TLS |
| `HERMES_ALLOWED_ORIGINS` | Production CORS allowlist |
| `HERMES_BRIDGE_ENABLED` | Enable Hermes bridge |
| `HERMES_BRIDGE_KEY` | Gateway-to-Hermes bridge authentication |
| `HERMES_BRIDGE_BASE_PATH` | Public Hermes bridge path |
| `HERMES_UPSTREAM_URL` | Hermes upstream URL |
| `HERMES_UPSTREAM_KEY` | Hermes upstream key |
| `HERMES_REQUEST_TIMEOUT_MS` | Upstream timeout, default `15000` |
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

## Production

Current public gateway: `https://awwal.khanect.com`.

Deployment and phone pairing: [`../deploy/khanect/ANDROID_CONNECT.md`](../deploy/khanect/ANDROID_CONNECT.md).

Smoke:

```bash
curl -s https://awwal.khanect.com/
curl -s -H "Authorization: Bearer $GATEWAY_API_KEY" \
  https://awwal.khanect.com/api/setup/discover
```
