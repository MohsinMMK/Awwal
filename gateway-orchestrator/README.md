# Awwal Gateway Orchestrator

Express gateway and server-side agent bridge layer for Awwal Android.

Responsibilities:

- bearer authentication and trusted-origin enforcement
- account grants, local recovery codes, compatibility setup codes and operator surfaces
- SSE chat streaming and action routing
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
  the process is not draining.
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
| `GET`/`POST` | `/api/chat/stream` | `chat:write` | SSE chat stream |
| `GET` | `/api/chat/runs/:runId` | `chat:write` | Poll a run status after a dropped stream |
| `POST` | `/api/chat/attachments` | `attachments:write` | Upload capability-gated attachment |
| `DELETE` | `/api/chat/attachments/:attachmentId` | `attachments:write` | Delete upload reference |
| `POST` | `/api/chat/action` | `chat:write` | Route SDUI/runtime action |
| `GET` | `/api/agents` | `agents:read` | List connected agents |
| `GET` | `/api/agents/:agentId/capabilities` | `agents:read` | Agent capabilities |
| `GET` | `/api/agents/:agentId/sessions` | `agents:read` | List native stored sessions |
| `POST` | `/api/agents/:agentId/sessions` | `agents:execute` | Create a native session |
| `POST` | `/api/agents/:agentId/sessions/:sessionId/activate` | `agents:execute` | Activate a stored session |
| `GET` | `/api/agents/:agentId/sessions/:sessionId/messages` | `agents:read` | Page native session history |
| `GET` | `/api/agents/:agentId/commands` | `agents:read` | List the live mobile-safe command catalog |
| `GET` | `/api/agents/:agentId/commands/complete` | `agents:read` | Complete live slash commands |
| `POST` | `/api/agents/:agentId/commands/execute` | `agents:execute` | Execute command |
| `GET` | `/api/devices` | `owner:manage` | List active phones |
| `DELETE` | `/api/devices/:deviceId` | `owner:manage` | Revoke a phone |
| `POST`/`GET` | `/api/vault/pairing-tokens` | `owner:manage` + vault access | Create/list agent pairing tokens |
| `GET` | `/api/audit/events` | `owner:manage` | Recent audit events |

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

Public Gateway and Cloud access remain retired (HTTP 410) by operator direction. Current source changes are verified locally and in CI; they do not restore or deploy those services. See [`docs/codebase-review-2026-10-09.md`](../docs/codebase-review-2026-10-09.md) for scope, exact verification commands, and limitations.
