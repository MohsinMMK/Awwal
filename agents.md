# Awwal - Current Project Manual

**Repository:** [github.com/MohsinMMK/awwal](https://github.com/MohsinMMK/awwal) (private)

Awwal is a mobile-first AI agent messaging system:

- Native Android Jetpack Compose app in `android-client-shell`
- Express + SSE gateway in `gateway-orchestrator`
- Server-side agent bridges for Hermes and optional OpenClaw
- Khanect VPS deployment at `https://awwal.khanect.com`

This file describes the current project state only.

## Architecture

```mermaid
flowchart LR
  Phone["Android app\ncom.universal.messenger"]
  Gateway["Awwal Gateway\nHTTPS + SSE"]
  Hermes["Hermes\n127.0.0.1:8642"]
  OpenClaw["OpenClaw\n127.0.0.1:18789"]

  Phone -->|"Bearer GATEWAY_API_KEY"| Gateway
  Phone -->|"/api/chat/requests + /api/chat/stream"| Gateway
  Gateway -->|"server-side bridge keys"| Hermes
  Gateway -.->|"optional bridge"| OpenClaw
```

| Layer | Role | Secrets on phone |
| --- | --- | --- |
| Android app | Chat UI, Home inbox, agent picker, setup, settings, diagnostics | `GATEWAY_API_KEY` only |
| Gateway | Auth, setup QR/codes, short-lived chat requests, SSE, media bounds, agent registry, bridges | All bridge/upstream keys |
| Hermes | Inference and tools behind gateway bridge | Never on phone |

## Repository Layout

```text
android-client-shell/         Single Android app package: com.universal.messenger
gateway-orchestrator/         Express gateway, setup/admin pages, SSE, bridge adapters
deploy/khanect/               Khanect VPS operator snippets
docs/                         Current release/readiness docs
scripts/                      VPS, release, smoke, and helper scripts
test.sh                       Local gateway + Android scaffold verification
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
versionName = 1.0.6
versionCode = 6
```

### Current Mobile UI

- Home shows search, All/Pinned/Archived filters, conversation rows, and a centered empty state when no chats exist.
- Compact phone top-level screens use the Material 3 Expressive floating dock.
- Dock tabs: Home, Agents, Settings.
- Dock `+` opens the guided Connect Hermes setup sheet.
- Chat hides the app-level dock until the user taps back.
- Vault is not in the dock; open it from Settings -> Advanced.
- Setup uses a guided bottom sheet: Agent -> QR -> Verify -> Chat.

### Current Android Capabilities

- Room-backed conversations and inbox summaries
- Keystore-encrypted gateway key storage
- Gateway setup QR/link parsing
- CameraX + ML Kit QR scanning
- Ktor SSE streaming
- Gateway chat request path for attachment metadata/media upload
- Photo Picker, SAF, Sharesheet, and voice attachment UI
- Local notifications for queued retry
- WorkManager retry for failed messages
- Command palette and SDUI action approval
- Production Readiness Hub and diagnostics export

## Gateway

Important routes:

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| `GET` | `/` | none | Website landing page |
| `GET` | `/setup` | none | Operator setup page and QR generator |
| `GET` | `/admin` | in-page key | Operator health/audit console |
| `GET` | `/api/setup/discover` | Bearer gateway key | Gateway + agent health |
| `POST` | `/api/setup/codes` | Bearer gateway key | 15-minute single-use setup code |
| `GET` | `/api/setup/codes/:code` | none | Redeem setup code |
| `POST` | `/api/setup/connect-hermes` | Bearer gateway key | Register Hermes through gateway |
| `POST` | `/api/chat/requests` | Bearer gateway key | Create bounded chat/media request |
| `GET` | `/api/chat/stream` | Bearer gateway key | SSE chat stream |
| `GET` | `/api/agents` | Bearer gateway key | Connected agents |
| `GET` | `/api/audit/events` | Bearer gateway key | Recent audit events |

Hermes bridge routes are mounted under `/agents/hermes` when `HERMES_BRIDGE_ENABLED=true`. Bridge and upstream keys stay server-side.

Key environment variables:

| Variable | Purpose |
| --- | --- |
| `GATEWAY_API_KEY` | Android and operator API auth |
| `PUBLIC_GATEWAY_BASE_URL` | Canonical HTTPS gateway URL |
| `HERMES_BRIDGE_ENABLED` | Enable Hermes bridge routes |
| `HERMES_BRIDGE_KEY` | Gateway-to-bridge auth |
| `HERMES_UPSTREAM_URL` | Hermes loopback URL, usually `http://127.0.0.1:8642` |
| `HERMES_UPSTREAM_KEY` | Hermes upstream API key |
| `DATABASE_URL` | Optional Postgres store |
| `ENABLE_MOCK_AGENTS` | Local mock agents |
| `AWWAL_MAX_ATTACHMENT_BYTES` | Max bytes per attachment |
| `AWWAL_MAX_ATTACHMENTS_PER_REQUEST` | Max attachments per chat request |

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
  'hostname; uptime; systemctl is-active awwal-gateway caddy docker; docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"'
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
adb install -r build/outputs/apk/debug/AwwalAndroidClient-debug.apk
adb shell am start -n com.universal.messenger/com.universal.messenger.MainActivity
adb shell pm list packages | grep com.universal.messenger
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
