# Awwal - Current Project Manual

**Repository:** [github.com/MohsinMMK/awwal](https://github.com/MohsinMMK/awwal) (private)

Awwal is a mobile-first AI agent messaging system:

- Native Android Jetpack Compose app in `android-client-shell`
- Express + SSE gateway in `gateway-orchestrator`
- Server-side agent bridges for Hermes and optional OpenClaw
- Khanect VPS deployment at `https://awwal.khanect.com`

This file describes the current project state only.

## Agent Operating Mode

- Treat user requests as orchestratable goals: clarify only when blocked; plan, edit, test, report.
- In cmux, launch other CLIs, subagents, and agents to gather context or execute parallel work.
- This pi session mainly has opencode/OpenAI Codex models and opencode Go models.
- Paid Grok access is separate; use Grok Composer 2.5 when its model/context is better for task.
- One lead agent owns final changes. Report concise: outcome, files, tests, blockers.

### cmux / Grok Composer Delegation

Use this workflow when the user asks to use Grok Composer, c-max/cmux, another terminal tab, or another running AI session for research/review.

1. Discover the target session:
   ```bash
   cmux tree --all --id-format both
   cmux read-screen --surface <surface-ref> --scrollback --lines 80
   ```
   Current common target: workspace `Grok composer`, surface title `grok`, model line `Composer 2.5`.
2. Send the task prompt to that surface instead of doing the work locally:
   ```bash
   cmux send --surface <surface-ref> "<full task prompt>"
   cmux send-key --surface <surface-ref> Enter
   ```
   If `cmux paste-buffer` says `Surface is not a terminal`, use `cmux send` directly.
3. Monitor progress and read results:
   ```bash
   cmux read-screen --surface <surface-ref> --scrollback --lines 200
   ```
4. For long or detailed results, ask the other session to write an artifact outside the repo, then read it locally:
   ```text
   Write the full result to /tmp/<descriptive-name>.md. Do not edit repo. Print DONE and path.
   ```
5. Verify completion before using results. Require all practical signals:
   ```bash
   cmux read-screen --surface <surface-ref> --scrollback --lines 120
   ls -l /tmp/<descriptive-name>.md
   tail -40 /tmp/<descriptive-name>.md
   ```
   Completion signals: terminal back at prompt/idle, no active `Waiting for response` / `Thinking` / tool spinner, screen shows `DONE` or `Turn completed`, artifact exists with non-zero size, artifact tail has expected ending (for example `End of brief`). If any signal missing, keep monitoring or ask session to print `DONE + path` again.
6. Lead session synthesizes and applies changes. Other session does research/review unless explicitly asked to edit. Keep secrets out of prompts and artifacts.

## Architecture

```mermaid
flowchart LR
  Phone["Android app\ncom.universal.messenger"]
  Gateway["Awwal Gateway\nHTTPS + SSE"]
  Hermes["Hermes\n127.0.0.1:8642"]
  OpenClaw["OpenClaw\n127.0.0.1:18789"]

  Phone -->|"Bearer GATEWAY_API_KEY"| Gateway
  Phone -->|"/api/chat/stream + /api/chat/action"| Gateway
  Gateway -->|"server-side bridge keys"| Hermes
  Gateway -.->|"optional bridge"| OpenClaw
```

| Layer | Role | Secrets on phone |
| --- | --- | --- |
| Android app | Chat UI, Home inbox, agent picker, setup, settings, diagnostics | `GATEWAY_API_KEY` only |
| Gateway | Auth, setup QR/codes, SSE chat stream, SDUI action routing, agent registry, bridges | All bridge/upstream keys |
| Hermes | Inference and tools behind gateway bridge | Never on phone |

## Repository Layout

```text
android-client-shell/         Single Android app package: com.universal.messenger
gateway-orchestrator/         Express gateway, setup/admin pages, SSE, bridge adapters
deploy/                       Systemd units + reverse-proxy snippets (awwal, hermes, openclaw)
deploy/khanect/               Khanect VPS nginx site, gateway.env template, connect guide
docs/                         Current release/readiness docs
scripts/                      VPS, release, smoke, and helper scripts
test.sh                       Local gateway + Android scaffold verification
.github/workflows/            CI (gateway + android) and android-release.yml
```

## Android App

Current package:

```text
com.universal.messenger
```

There are no `dev`, `staging`, or `prod` app flavors. The same installed app points to any gateway through the setup QR/link flow or Settings.

Build commands:

```bash
cd android-client-shell
./gradlew assembleDebug
./gradlew assembleDebug -Pawwal.gateway.url=https://awwal.khanect.com
./gradlew assembleRelease
```

APK paths:

```text
android-client-shell/build/outputs/apk/debug/AwwalAndroidClient-debug.apk
android-client-shell/build/outputs/apk/release/AwwalAndroidClient-release.apk
```

Current local app version:

```text
versionName = 1.0.25
versionCode = 25
```

### Current Mobile UI

- Home shows search, All/Pinned/Archived filters, conversation rows, and a centered empty state when no chats exist.
- Compact phone top-level screens use the Material 3 Expressive floating dock.
- Dock tabs: Home, Agents, Settings.
- Dock `+` opens the guided Connect Hermes setup sheet.
- Chat hides the app-level dock until the user taps back.
- Vault is not in the dock; open it from Settings -> Advanced.
- Setup uses a Material 3 Expressive guided bottom sheet: Agent -> QR -> Verify -> Chat.
- Setup header is dynamic (`Connect Hermes` / `Connect OpenClaw`) with a compact copy-brief icon for AI-assisted VPS setup instructions.
- Setup step rail shows icon + label only for the active step; completed/future steps collapse to faded icon-only chips.
- QR setup step separates VPS key retrieval from website QR generation, shows Website + Scan QR in one row, and includes a paste area for setup code/link fallback.

### Current Android Capabilities

- Room-backed conversations and inbox summaries
- Keystore-encrypted gateway key storage
- Gateway setup QR/link parsing
- CameraX + ML Kit QR scanning
- Ktor SSE streaming
- Photo Picker, SAF, Sharesheet, and voice attachment UI
- Local notifications for queued retry
- WorkManager retry for failed messages
- Command palette and SDUI action approval
- Runtime capability model stored per agent (Room schema version 7)
- Native connected-agent approval dialog from `ACTION_FRAME kind=approval_request`
- Run-aware stop action when connected agent advertises `runStop`
- Capability-gated attachment handling; connected mode blocks unsupported uploads instead of fake OCR
- Production Readiness Hub and diagnostics export

## Gateway

Routes used by the Android client (phone contract):

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| `GET` | `/api/setup/discover` | Bearer gateway key | Gateway + agent health |
| `POST` | `/api/setup/codes` | Bearer gateway key | 15-minute single-use setup code |
| `GET` | `/api/setup/codes/:code` | none | Redeem setup code |
| `POST` | `/api/setup/connect-hermes` | Bearer gateway key | Register Hermes through gateway |
| `GET` | `/api/chat/stream` | Bearer gateway key | SSE chat stream |
| `POST` | `/api/chat/stream` | Bearer gateway key | JSON stream request with attachment references |
| `POST` | `/api/chat/attachments` | Bearer gateway key | Capability-gated raw attachment upload |
| `DELETE` | `/api/chat/attachments/:attachmentId` | Bearer gateway key | Delete uploaded attachment |
| `POST` | `/api/chat/action` | Bearer gateway key | SDUI/runtime action routing |
| `GET` | `/api/agents` | Bearer gateway key | List connected agents |
| `POST` | `/api/agents/connect` | Bearer gateway key + trusted origin | Register a non-Hermes agent |
| `DELETE` | `/api/agents/:agentId` | Bearer gateway key + trusted origin | Disconnect an agent |
| `GET` | `/api/agents/:agentId/commands` | Bearer gateway key | List slash commands |
| `POST` | `/api/agents/:agentId/commands/execute` | Bearer gateway key + trusted origin | Execute a slash command |
| `POST` | `/api/vault/pairing-tokens` | Bearer gateway key + vault access | Create pairing token |
| `GET` | `/api/vault/pairing-tokens` | Bearer gateway key + vault access | List pairing tokens |
| `PATCH` | `/api/vault/pairing-tokens/:tokenId` | Bearer gateway key + vault access | Update pairing token |
| `POST` | `/api/vault/pairing-tokens/:tokenId/regenerate` | Bearer gateway key + vault access | Rotate pairing token secret |
| `POST` | `/api/vault/revoke` | Bearer gateway key + vault access | Revoke pairing token |
| `GET` | `/api/audit/events` | Bearer gateway key | Recent audit events |

Operator/setup surface only (not in the phone contract):

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/` | Website landing page |
| `GET` | `/setup` | Operator setup wizard |
| `GET` | `/admin` | Operator health/audit console (in-page key) |
| `GET` | `/api/setup/mobile-bundle` | Single-call gateway URL + key + deep link for QR generators |
| `POST` | `/api/agents/claim` | Claim a pre-registered agent |
| `GET` | `/api/agents/:agentId/sessions` | List agent sessions |
| `GET` | `/api/agents/:agentId/capabilities` | List agent capabilities |
| `GET`/`POST` | `/api/mock-agents/:agentId/...` | Local mock-agent surfaces (when `ENABLE_MOCK_AGENTS=true`) |

Hermes bridge routes are mounted under `/agents/hermes` (path configurable via `HERMES_BRIDGE_BASE_PATH`) when `HERMES_BRIDGE_ENABLED=true`. OpenClaw bridge is mounted under `/agents/openclaw` when `OPENCLAW_BRIDGE_ENABLED=true`. All bridge and upstream keys stay server-side.

Key environment variables:

| Variable | Purpose |
| --- | --- |
| `NODE_ENV` | `development` (default) / `staging` / `production`. Staging and production disable mock/seed defaults. |
| `PORT` | Gateway HTTP port (default `3000`). |
| `GATEWAY_API_KEY` | Android and operator API auth. |
| `PUBLIC_GATEWAY_BASE_URL` | Canonical HTTPS gateway URL (used in setup responses). |
| `TRUST_PROXY` | `1`/`true` to honor `X-Forwarded-*` (enable behind nginx). |
| `AWWAL_GATEWAY_DATA_FILE` | JSON store path (default `./.awwal-gateway-store.json`). |
| `DATABASE_URL` | Optional Postgres store; falls back to JSON file. |
| `TLS_KEY_PATH` / `TLS_CERT_PATH` | Optional built-in TLS (otherwise terminate at nginx). |
| `HERMES_ALLOWED_ORIGINS` | Comma-separated CORS allowlist (production only). |
| `HERMES_BRIDGE_ENABLED` | Mount `/agents/hermes` bridge routes. |
| `HERMES_BRIDGE_KEY` | Gateway-to-bridge auth. |
| `HERMES_BRIDGE_BASE_PATH` | Public bridge path (default `/agents/hermes`). |
| `HERMES_UPSTREAM_URL` | Hermes loopback URL (default `http://127.0.0.1:8642`). |
| `HERMES_UPSTREAM_KEY` | Hermes upstream API key. |
| `HERMES_REQUEST_TIMEOUT_MS` | Upstream request timeout (default `15000`). |
| `AWWAL_ATTACHMENT_MAX_BYTES` | Raw attachment upload size cap (default `10485760`). |
| `AWWAL_ATTACHMENT_TTL_MS` | Upload reference TTL before stream redemption (default `900000`). |
| `AWWAL_ATTACHMENT_MIME_ALLOWLIST` | Comma-separated accepted MIME types (default image/jpeg,image/png,image/webp,application/pdf,text/plain). |
| `OPENCLAW_BRIDGE_ENABLED` | Mount `/agents/openclaw` bridge routes. |
| `OPENCLAW_BRIDGE_KEY` / `OPENCLAW_UPSTREAM_URL` / `OPENCLAW_UPSTREAM_KEY` / `OPENCLAW_BRIDGE_BASE_PATH` | OpenClaw bridge wiring (default upstream `http://127.0.0.1:18789`). |
| `ENABLE_MOCK_AGENTS` | Local mock agents (off by default in staging/prod). |
| `ENABLE_DEV_SEED` | Seed dev agents (off by default in staging/prod). |
| `ENABLE_BRIDGE_SEED` | Auto-register bridge agents on first boot. |

## Khanect VPS

Current production gateway:

```text
https://awwal.khanect.com
```

SSH:

```bash
ssh -i ~/.ssh/codex-hostinger-admin -o StrictHostKeyChecking=accept-new root@194.164.149.3
```

Health check:

```bash
ssh -i ~/.ssh/codex-hostinger-admin root@194.164.149.3 \
  'hostname; uptime; systemctl is-active awwal-gateway nginx; ss -tlnp | grep -E ":80|:443|:3000|:8642"'
```

Fetch current gateway API key for setup pairing (do not commit the value):

```bash
ssh -i ~/.ssh/codex-hostinger-admin -o StrictHostKeyChecking=accept-new root@194.164.149.3 \
  'sudo sed -n "s/^GATEWAY_API_KEY=//p" /etc/awwal/gateway.env | head -n1'
```

Copy key to local clipboard for QR/setup website:

```bash
ssh -i ~/.ssh/codex-hostinger-admin -o StrictHostKeyChecking=accept-new root@194.164.149.3 \
  'sudo sed -n "s/^GATEWAY_API_KEY=//p" /etc/awwal/gateway.env | head -n1' | tr -d '\r\n' | pbcopy
```

Deploy gateway:

```bash
SKIP_DNS=1 DEPLOY_HOST=root@194.164.149.3 ./scripts/bootstrap-khanect-vps.sh
```

Verify:

```bash
curl -s https://awwal.khanect.com/
curl -s -H "Authorization: Bearer $GATEWAY_API_KEY" \
  https://awwal.khanect.com/api/setup/discover
```

## Install From GitHub

GitHub Actions workflow:

```text
.github/workflows/android-release.yml
```

Default output:

```text
AwwalAndroidClient-debug.apk
```

The workflow accepts:

| Input | Default |
| --- | --- |
| `gateway_url` | `https://awwal.khanect.com` |
| `include_api_key` | `false` |
| `publish_release` | `false` |

Use workflow artifacts for normal operator testing. Use GitHub Releases only when `publish_release=true` or a `v*` tag is pushed.

## Testing

Gateway unit tests:

```bash
cd gateway-orchestrator && npm test
```

Android checks:

```bash
cd android-client-shell
./gradlew testDebug lintDebug assembleDebug --no-daemon
./gradlew assembleRelease --no-daemon
```

Install and launch on emulator:

```bash
cd android-client-shell
~/Library/Android/sdk/platform-tools/adb install -r build/outputs/apk/debug/AwwalAndroidClient-debug.apk
~/Library/Android/sdk/platform-tools/adb shell am start -n com.universal.messenger/com.universal.messenger.MainActivity
~/Library/Android/sdk/platform-tools/adb shell pm list packages | grep com.universal.messenger
```

Full local smoke:

```bash
cd gateway-orchestrator && npm start
cd ..
export GATEWAY_API_KEY=your-local-or-vps-key
./test.sh
```

Visual smoke checklist:

- Home empty state is visible on fresh install.
- Floating dock is visible on Home, Agents, Settings.
- Dock is hidden in Chat.
- Dock `+` opens Connect Hermes.
- Setup QR/paste flow saves gateway URL and access key.
- Add Hermes registers through `/api/setup/connect-hermes`.
- Sending `hi` streams a response or shows a clear error state.
- Runtime activity pills show tool/thinking/memory/approval/run/session frames when gateway emits them.
- Approval request frames open native approve/deny dialog.
- Unsupported connected attachments fail visibly and do not produce mock OCR/cards.

## Troubleshooting

| Symptom | Check |
| --- | --- |
| No dock | Leave Chat with back; setup sheet may be covering Home |
| Empty state missing | Home has at least one conversation; clear app data or archive/delete chats |
| Phone cannot chat | Settings URL/key, gateway health, Hermes registration |
| Setup QR rejected | Regenerate a 15-minute Awwal setup code |
| `/setup` missing | Deploy current gateway |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | `adb uninstall com.universal.messenger`, then install again |
| Gateway upstream unhealthy | Check `HERMES_UPSTREAM_KEY` and Hermes on `127.0.0.1:8642` |
| `./test.sh` auth failures | Export `GATEWAY_API_KEY` |
