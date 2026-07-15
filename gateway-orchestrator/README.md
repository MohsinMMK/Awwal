# Awwal Gateway Orchestrator

Express gateway and server-side agent bridge layer for Awwal Android.

Responsibilities:

- bearer authentication and trusted-origin enforcement
- account grants, local recovery codes, compatibility setup codes and operator surfaces
- SSE chat streaming and action routing
- capability-gated attachment upload references
- connected-agent registry, sessions, commands, and audit events
- Hermes bridge and optional OpenClaw bridge
- JSON-file persistence with optional Postgres

Android 1.1+ stores a per-phone device token in Android Keystore. The token is scoped to
one Gateway and can be revoked independently. `GATEWAY_API_KEY` remains an operator and
90-day legacy-migration credential; it is never returned by the account setup flow.
Bridge and upstream keys remain server-side.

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
| `GET` | `/.well-known/awwal-gateway` | none | Stable Gateway identity and pairing capability |
| `POST` | `/api/setup/exchange` | 60-second signed grant | Create one device credential |
| `POST` | `/api/setup/local-exchange` | five-minute local code | Cloud-independent recovery |
| `POST` | `/api/setup/migrate-device` | operator | Replace a legacy phone key with a device credential |
| `GET` | `/api/setup/discover` | `gateway:read` | Gateway and agent health |
| `POST` | `/api/setup/connect-hermes` | `owner:manage` | Register Hermes through Gateway |
| `GET`/`POST` | `/api/chat/stream` | `chat:write` | SSE chat stream |
| `POST` | `/api/chat/attachments` | `attachments:write` | Upload capability-gated attachment |
| `DELETE` | `/api/chat/attachments/:attachmentId` | `attachments:write` | Delete upload reference |
| `POST` | `/api/chat/action` | `chat:write` | Route SDUI/runtime action |
| `GET` | `/api/agents` | `agents:read` | List connected agents |
| `GET` | `/api/agents/:agentId/commands` | `agents:read` | List commands |
| `POST` | `/api/agents/:agentId/commands/execute` | `agents:execute` | Execute command |
| `GET` | `/api/devices` | `owner:manage` | List active phones |
| `DELETE` | `/api/devices/:deviceId` | `owner:manage` | Revoke a phone |
| `POST`/`GET` | `/api/vault/pairing-tokens` | `owner:manage` + vault access | Create/list agent pairing tokens |
| `GET` | `/api/audit/events` | `owner:manage` | Recent audit events |

## Operator-Only Surface

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/` | Landing page |
| `GET` | `/setup` | Setup wizard |
| `GET` | `/admin` | Health/audit console |
| `POST` | `/api/setup/local-codes` | Create a five-minute recovery code |
| `POST` | `/api/setup/codes` | Create a legacy setup code during the compatibility window |
| `GET` | `/api/setup/mobile-bundle` | Retired; returns `410` and never exposes the operator key |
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
| `GATEWAY_API_KEY` | Operator/recovery credential; legacy phone access only while compatibility is enabled |
| `AWWAL_GATEWAY_ID` | Stable UUID generated during VPS enrollment |
| `AWWAL_OWNER_ACCOUNT_ID` | Owning Cloud account UUID |
| `AWWAL_CONTROL_PLANE_ISSUER` | Exact Awwal Cloud JWT issuer |
| `AWWAL_CONTROL_PLANE_JWKS_URL` | Cloud signing-key endpoint |
| `AWWAL_CONTROL_PLANE_JWKS_PATH` | Installer-pinned JWKS fallback |
| `AWWAL_GATEWAY_PRIVATE_KEY_PATH` | Gateway Ed25519 identity private key |
| `AWWAL_HEARTBEAT_URL` | Minimal signed status endpoint |
| `AWWAL_ENABLE_LEGACY_PHONE_AUTH` | Compatibility switch; operator use remains available when `false` |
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
curl -s https://awwal.khanect.com/healthz
curl -s https://awwal.khanect.com/readyz
ssh khanect-vps 'sudo khanect doctor'
```
