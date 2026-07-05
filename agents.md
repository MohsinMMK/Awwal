# Awwal - Project & Agents Manual

Welcome to the **Awwal** system manual. This document describes the architecture, directory layout, mobile onboarding flow, production deployment, and the fastest ways to test the stack end to end.

**Repository:** [github.com/MohsinMMK/awwal](https://github.com/MohsinMMK/awwal) (private)

---

## Overview

Awwal is a premium AI agent messaging platform with:

- A native **Android Jetpack Compose** client (`android-client-shell`)
- An **Express + SSE** gateway orchestrator (`gateway-orchestrator`)
- Optional **agent bridges** that proxy to upstream runtimes (Hermes on loopback `:8642`, OpenClaw on `:18789`)

The Android app uses offline-first **MVI (Model-View-Intent)** with Room v6 caching, Server-Driven UI (SDUI) widgets, timeline motion, gateway-mediated multi-modal attachments (Photo Picker / SAF / share / voice), inbox search/pin/archive, a Production Readiness Hub, and Keystore-encrypted gateway credentials.

Android UI is on the **Material 3 Expressive alpha path for all flavors**. Screen code should use Awwal/Hermes wrapper components from `ui/theme` instead of scattering raw Material alpha APIs directly through feature screens.

**Day-to-day use is mobile-first.** After one-time VPS + provider setup, operators connect phones via the setup wizard; chat, agents, and settings live in the app.

---

## System Architecture

```mermaid
flowchart LR
  Phone["Android app\n(GATEWAY_API_KEY only)"]
  Gateway["Awwal Gateway\nHTTPS / SSE"]
  Hermes["Hermes Agent\n127.0.0.1:8642"]
  OpenClaw["OpenClaw\n127.0.0.1:18789"]

  Phone -->|"Bearer GATEWAY_API_KEY"| Gateway
  Phone -->|"/api/chat/requests\nmedia upload"| Gateway
  Gateway -->|"/api/chat/stream\nSSE frames"| Phone
  Gateway -->|"HERMES_BRIDGE_KEY + HERMES_UPSTREAM_KEY"| Hermes
  Gateway -.->|"optional"| OpenClaw
```

| Layer | Role | Secrets on phone? |
|-------|------|-------------------|
| **Android app** | Chat UI, agent picker, settings, onboarding, local media selection/recording | `GATEWAY_API_KEY` only |
| **Gateway** | Auth, short-lived chat requests, media bounds, agent registry, SSE routing, setup APIs, bridges | All bridge/upstream keys stay server-side |
| **Hermes (VPS)** | Inference + tools via OAuth or API keys | Never on phone |

**Production example (Khanect VPS):**

| Item | Value |
|------|--------|
| Gateway URL | `https://awwal.khanect.com` |
| Hermes bridge | `https://awwal.khanect.com/agents/hermes` |
| Operator setup page | `https://awwal.khanect.com/setup` |
| Hermes upstream | `http://127.0.0.1:8642` (loopback only) |

See `deploy/khanect/ANDROID_CONNECT.md` for VPS-specific steps.

### Quick VPS / MCP access notes

SSH:

```bash
ssh -i ~/.ssh/codex-hostinger-admin -o StrictHostKeyChecking=accept-new root@194.164.149.3
```

Fast health check:

```bash
ssh -i ~/.ssh/codex-hostinger-admin root@194.164.149.3 \
  'hostname; uptime; systemctl is-active awwal-gateway caddy docker; docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"'
```

Docker MCP gateway profile:

```bash
# pi MCP config uses this profile
~/.pi/agent/mcp.json → docker mcp gateway run --profile servers

# Hostinger server in Docker MCP profile
docker mcp profile server ls | grep hostinger
# Secret name expected by catalog
docker mcp catalog server inspect mcp/docker-mcp-catalog:latest hostinger-mcp-server | grep -A2 secrets
```

Hostinger MCP calls in pi: if `hostinger_VPS_*` wrapper returns 503/timeouts, call through `hostinger_mcp-exec` with unprefixed tool names:

```json
{"name":"VPS_getVirtualMachinesV1","arguments":{}}
{"name":"VPS_getVirtualMachineDetailsV1","arguments":{"virtualMachineId":1222580}}
```

Useful IDs/state:

| Item | Value |
|------|-------|
| VPS ID | `1222580` |
| VPS IP | `194.164.149.3` |
| SSH user | `root` |
| SSH key | `~/.ssh/codex-hostinger-admin` |
| Hermes container | `hermes` |
| Hermes port | `127.0.0.1:8642` |
| Gateway service | `awwal-gateway` |
| HTTPS proxy | `caddy` (`nginx` may be disabled/failed because Caddy owns `:80`/`:443`) |

---

## Codebase Structure

```
├── agents.md                          # This file (source of truth)
├── docs/
│   ├── production-readiness-plan.md   # Active production roadmap
│   └── android-apk-release-flow.md    # GitHub Actions staging APK workflow
├── test.sh                            # Local gateway + Android scaffold verification
├── scripts/
│   ├── bootstrap-khanect-vps.sh       # Sync gateway to VPS, systemd, secrets scaffold
│   ├── deploy-gateway.sh              # Lightweight gateway-only deploy
│   ├── hostinger-add-awwal-dns.sh     # DNS helper for awwal.khanect.com
│   ├── full-smoke.sh                  # Extended smoke (unit tests + emulator path)
│   └── extract-gateway-pin.sh         # TLS pin helper for staging/prod APKs
├── deploy/
│   ├── awwal-gateway.service          # systemd unit
│   ├── hermes-gateway.service         # Reference Hermes unit
│   └── khanect/                       # Khanect VPS snippets + ANDROID_CONNECT.md
├── .github/workflows/
│   ├── ci.yml                         # Gateway tests, Android unit tests, test.sh
│   └── android-release.yml            # Staging APK artifacts + tagged releases
├── gateway-orchestrator/              # Node.js SSE gateway
│   ├── server.js                      # Express app, chat requests/stream, agents, vault, web console
│   ├── config.js                      # Env-driven config (bridges, auth, store)
│   ├── middleware/requireGatewayAuth.js
│   ├── setup/
│   │   ├── mobileSetupRoutes.js       # /setup page, codes, discover, connect-hermes
│   │   ├── renderSetupPage.js         # Operator QR generator HTML
│   │   └── renderAdminConsole.js      # Operator /admin console
│   ├── adapters/
│   │   ├── hermesBridge.js            # Proxies /agents/hermes → upstream Hermes
│   │   ├── openclawBridge.js
│   │   └── index.js
│   ├── store/                         # file or postgres persistence
│   ├── migrations/
│   └── test/                          # node --test suites
└── android-client-shell/              # Kotlin / Compose Android app
    ├── build.gradle.kts               # dev / staging / prod flavors
    ├── settings.gradle.kts            # rootProject.name = AwwalAndroidClient
    └── src/main/java/com/universal/messenger/
        ├── MainActivity.kt            # Shell entry, deep links (awwal://, https /setup)
        ├── prefs/
        │   ├── GatewayPreferences.kt
        │   └── KeystoreSecretStore.kt   # AES-GCM gateway key encryption (Android Keystore)
        ├── network/
        │   ├── StreamProcessor.kt     # Ktor chat request/SSE + setup/discover/connect APIs
        │   ├── GatewayHttpClientFactory.kt
        │   ├── GatewayAuthProvider.kt # Runtime API key override
        │   └── ConnectionBundle.kt    # Deep link + setup code parser
        ├── viewmodel/ChatViewModel.kt # MVI state machine
        ├── model/InboxModels.kt       # Home inbox search + filter models
        ├── db/                        # Room v6: timeline, sessions, pin/archive, delivery status
        ├── scanner/QrScannerActivity.kt   # CameraX + ML Kit setup QR
        ├── notifications/AwwalNotifications.kt # Local channels (queued-send alerts)
        ├── attachments/
        │   ├── GatewayAttachmentEncoder.kt # Bounded content:// / file:// upload encoder
        │   └── ShareIntentParser.kt        # Share-into-Awwal (ACTION_SEND)
        ├── diagnostics/
        │   ├── DiagnosticsReport.kt         # Redacted support export
        │   └── ProductionReadiness.kt       # 27-feature free-only readiness evaluator
        ├── work/AgentRetryWorker.kt       # WorkManager failed-message retry
        └── ui/
            ├── shell/HermesAppShell.kt    # Home inbox / Agents / Settings dock
            ├── shell/HomeInboxPresentation.kt # Search, pin, archive filters
            ├── onboarding/OnboardingWizard.kt
            ├── settings/
            │   ├── SettingsScreen.kt
            │   ├── ProductionReadinessHub.kt  # Settings readiness map + actions
            │   └── GatewayHealthCard.kt       # Discover health (bridge/upstream)
            ├── chat/                      # Timeline, bubbles, input, command palette
            │   ├── CommandPaletteSheet.kt
            │   ├── MessageContextMenu.kt
            │   └── ConversationShare.kt
            ├── agents/                    # Agent picker + catalog
            └── theme/                     # UniversalMessengerTheme, HermesTokens, Awwal wrappers, adaptive width
```

---

## Gateway API Surface

### Mobile setup (production onboarding)

| Method | Path | Auth | Purpose |
|--------|------|------|---------|
| `GET` | `/setup` | — | Operator HTML page + QR generator |
| `GET` | `/api/setup/discover` | Bearer `GATEWAY_API_KEY` | Gateway + Hermes health and registered agents |
| `POST` | `/api/setup/connect-hermes` | Bearer `GATEWAY_API_KEY` | One-tap Hermes registration (server-side manifest) |
| `POST` | `/api/setup/codes` | Bearer `GATEWAY_API_KEY` | 15-minute single-use setup code |
| `GET` | `/api/setup/codes/:code` | — | Redeem code → gateway URL + API key (single use) |
| `GET` | `/api/setup/mobile-bundle` | Bearer `GATEWAY_API_KEY` | Full deep link for operators |

Deep link scheme: `awwal://connect?code=…` or `awwal://connect?gw=…&key=…&agent=hermes`

HTTPS setup links: `https://<gateway>/setup?code=…`

### Core chat & agents

| Method | Path | Auth | Purpose |
|--------|------|------|---------|
| `GET` | `/` | — | Web console (local dev / operator browser tests) |
| `POST` | `/api/chat/requests` | Bearer `GATEWAY_API_KEY` | Create short-lived text/media chat request, returns `requestId` |
| `GET` | `/api/chat/stream` | Bearer `GATEWAY_API_KEY` | SSE chat stream by `requestId` or legacy `prompt` query |
| `POST` | `/api/chat/action` | Bearer `GATEWAY_API_KEY` | SDUI / card actions |
| `GET` | `/api/agents` | Bearer `GATEWAY_API_KEY` | Connected agent list |
| `POST` | `/api/agents/connect` | Bearer + trusted origin | Register custom agent endpoint |
| `POST` | `/api/agents/claim` | Bearer `GATEWAY_API_KEY` | Claim agent via pairing token |
| `GET` | `/api/audit/events` | Bearer `GATEWAY_API_KEY` | Recent gateway audit events (Settings refresh) |

### Operator consoles

| Method | Path | Auth | Purpose |
|--------|------|------|---------|
| `GET` | `/` | — | Local dev web console |
| `GET` | `/setup` | — | Mobile setup page + QR generator |
| `GET` | `/admin` | — | Operator health/audit console (uses gateway API key in-page) |

### Agent bridges (server-side keys)

When `HERMES_BRIDGE_ENABLED=true`, the gateway mounts:

- `GET /agents/hermes/manifest`
- `GET /agents/hermes/stream` for legacy text-only stream requests
- `POST /agents/hermes/stream` for gateway-created requests with attachment context
- `POST /agents/hermes/action`
- `POST /agents/hermes/commands/execute`
- Auth: `Authorization: Bearer HERMES_BRIDGE_KEY` (gateway ↔ bridge only; **not** on phone)

Upstream Hermes uses `HERMES_UPSTREAM_URL` + `HERMES_UPSTREAM_KEY` from `/opt/hermes/data/.env` on the VPS. Bridge POST streams forward attachment metadata/base64 under `metadata.awwal.attachments` to the OpenAI-compatible upstream request body.

### Key environment variables

| Variable | Purpose |
|----------|---------|
| `GATEWAY_API_KEY` | Mobile + authenticated API access |
| `PUBLIC_GATEWAY_BASE_URL` | Canonical HTTPS URL (setup page, manifests) |
| `HERMES_BRIDGE_ENABLED` | Enable `/agents/hermes` bridge |
| `HERMES_BRIDGE_KEY` | Bridge auth (server-side) |
| `HERMES_UPSTREAM_URL` | e.g. `http://127.0.0.1:8642` |
| `HERMES_UPSTREAM_KEY` | Hermes `API_SERVER_KEY` |
| `AWWAL_MAX_ATTACHMENT_BYTES` | Max bytes per uploaded attachment before gateway rejects request (default 4 MiB) |
| `AWWAL_MAX_ATTACHMENTS_PER_REQUEST` | Max attachment count per chat request (default 6) |
| `AWWAL_JSON_BODY_LIMIT` | Express JSON body limit for request upload payloads (default `8mb`) |
| `DATABASE_URL` | Optional Postgres store (else JSON file) |
| `ENABLE_MOCK_AGENTS` | Dev mock Hermes/OpenClaw streams |

Examples: `gateway-orchestrator/.env.staging.example`, `deploy/khanect/gateway.env.example`

---

## Android App

### Build flavors

| Flavor | Package suffix | Default gateway | Mock fallback |
|--------|----------------|-----------------|---------------|
| `dev` | `.dev` | `http://10.0.2.2:3000` | Yes |
| `staging` | `.staging` | `https://staging.awwal.example.com` or `-Pawwal.gateway.url` | No |
| `prod` | — | `https://api.awwal.example.com` or override | No |

```bash
cd android-client-shell
./gradlew assembleDevDebug                              # local emulator
./gradlew assembleStagingDebug \
  -Pawwal.gateway.url=https://awwal.khanect.com           # Khanect staging
```

APK output: `build/outputs/apk/<flavor>/<type>/AwwalAndroidClient-<flavor>-<type>.apk`

**Current local app version:** `1.0.7` (`versionCode=7`). Staging package: `com.universal.messenger.staging`.

### UI system

- Root theme entrypoint: `UniversalMessengerTheme`.
- Current Compose baseline: `androidx.compose:compose-bom:2026.06.01`.
- Current Material 3 alpha: `androidx.compose.material3:material3:1.5.0-alpha23`.
- Adaptive navigation suite: `androidx.compose.material3:material3-adaptive-navigation-suite:1.4.0`.
- Shared Awwal controls live in `ui/theme/HermesTabUi.kt` and token groups live in `ui/theme/HermesTokens.kt`.
- Prefer `LocalHermesTokens.current` inside UI helpers and wrappers; avoid hardcoded `HermesAppTokens` in screen code unless building previews/defaults that intentionally need static fallback tokens.

Official references:

- Material 3 in Compose: https://developer.android.com/develop/ui/compose/designsystems/material3
- Custom design systems in Compose: https://developer.android.com/develop/ui/compose/designsystems/custom
- Compose Material 3 releases: https://developer.android.com/jetpack/androidx/releases/compose-material3
- Material 3 components: https://m3.material.io/components
- Adaptive navigation: https://developer.android.com/develop/adaptive-apps/guides/build-adaptive-navigation

### Material 3 Expressive component contract

Awwal uses custom product components, but they must behave like Material 3 components. The design rule is **custom Awwal appearance, official Material structure and behavior**.

Required for custom UI:

- Build wrappers from official Material/Compose primitives first: `Surface`, `Card`, `Button`, `IconButton`, `TextButton`, `OutlinedTextField`, `AssistChip`, `FilterChip`, `InputChip`, `ListItem`, `HorizontalFloatingToolbar`, `NavigationSuiteScaffold`, and `MaterialTheme`.
- Keep color, typography, and shape changes flowing through `UniversalMessengerTheme`, `MaterialTheme`, and `LocalHermesTokens.current`; do not hardcode one-off colors, radii, or text ramps in feature screens.
- Keep screen code consuming Awwal wrappers (`AwwalSearchField`, `AwwalSecureField`, `AwwalConnectedFilterChip`, `AwwalActionChip`, `AwwalInputChip`, `HermesGroupCard`, `HermesPrimaryAction`) instead of duplicating raw Material setup.
- Preserve Material interaction states: enabled, disabled, selected, pressed, focused, error, loading, and content descriptions where an icon/action is not self-explanatory.
- Preserve Android ergonomics: minimum practical touch targets, readable type scale, sufficient color contrast, clear focus order, keyboard/IME behavior for fields, and predictable back navigation.
- Use `AwwalExpressiveFloatingDock` for compact phone app-level navigation. It wraps the official Material 3 Expressive `HorizontalFloatingToolbar` with an attached `FloatingToolbarDefaults.VibrantFloatingActionButton`.
- Use `NavigationSuiteScaffold` for larger adaptive layouts, where the Material adaptive suite can choose rail/bar behavior by available space.
- Custom AI-specific pieces such as chat bubbles, streaming/thought indicators, agent cards, gateway health cards, readiness rows, attachment previews, and vault rows are allowed because Material does not ship those product-specific components.
- Do not introduce Material 2 components or mixed Material 2 theming. If a Material API is deprecated in the current alpha, prefer the official replacement once it is available and verified by local build/tests.

### Navigation (bottom dock)

Visible on **Home**, **Agents**, and **Settings** — **hidden inside Chat** (tap ← back first).

On compact phones, the dock is a Material 3 Expressive floating toolbar pill anchored bottom-center. The attached **+** action opens setup/Add Hermes from any top-level section. Larger screens keep the Material adaptive `NavigationSuiteScaffold` path.

| Tab | Purpose |
|-----|---------|
| **Home** | Inbox with search, All/Pinned/Archived filters, pin/archive row menus |
| **Agents** | Connected agents, **Add Hermes** |
| **Settings** | Gateway URL + encrypted access key, setup wizard, **Production Readiness Hub**, gateway health card, diagnostics export, gateway audit, Advanced → Vault |

**Vault** is not in the main dock; open via Settings → Advanced.

### Mobile connect flow

Phone never talks to Hermes directly. Flow is **Android app → Awwal Gateway → Hermes bridge → Hermes on VPS loopback**. Phone stores only `GATEWAY_API_KEY`; bridge/upstream keys stay server-side.

**Friendly path shown in current app UI:**

1. Operator opens `https://<gateway>/setup` on another device/browser.
2. Operator enters `GATEWAY_API_KEY` and generates a 15-minute setup link/QR.
3. Phone: Awwal setup wizard → **scan setup QR**, paste generated setup link, or open `awwal://connect?...` / `https://<gateway>/setup?code=...` deep link.
4. App saves gateway URL + access key, checks gateway health, then offers **Add Hermes** from the gateway.
5. Tap **Add Hermes**. App calls `/api/setup/connect-hermes`; no Hermes bridge key or upstream key is entered on phone.
6. Open Hermes chat and send `hi` to confirm streaming.

**Manual fallback shown in Settings:**

1. **Settings** → Server address `https://awwal.khanect.com` (or target gateway) + **Access key** (`GATEWAY_API_KEY`) → **Save**.
2. **Agents** → **Add Hermes**.
3. Open **Hermes** chat and send `hi`.

Setup QR scanning uses `QrScannerActivity` (CameraX + ML Kit). Paste and deep links remain supported fallbacks. Direct per-agent endpoint registration is treated as a server-admin/advanced path, not the primary mobile setup path.

### Permissions and deep links (`AndroidManifest.xml`)

Permissions:

- `android.permission.CAMERA` for setup QR scanning; camera feature is optional.
- `android.permission.RECORD_AUDIO` for foreground voice attachments.
- `android.permission.POST_NOTIFICATIONS` for queued-send retry notifications on Android 13+.

Deep links:

- `awwal://connect`
- `https://awwal.khanect.com/setup`
- `https://staging.awwal.example.com/setup`
- `https://api.awwal.example.com/setup`

---

## Install from GitHub

**Releases (phone-friendly):** [github.com/MohsinMMK/awwal/releases](https://github.com/MohsinMMK/awwal/releases)

- Latest: **[v1.0.7-staging](https://github.com/MohsinMMK/awwal/releases/tag/v1.0.7-staging)** — download **`AwwalAndroidClient-staging-debug.apk`** (friendly name; versioned copy + `.sha256` also attached).
- Tag push `v*` triggers CI build + GitHub Release (`prerelease: false` so Latest tracks the newest tag).
- The GitHub mobile app often cannot fetch **Actions artifacts**; use **Releases** or a mobile browser.

**CI:** `.github/workflows/android-release.yml` builds `assembleStagingDebug` for `https://awwal.khanect.com`.

| Input | Default | Notes |
|-------|---------|-------|
| `gateway_url` | `https://awwal.khanect.com` | Baked into `BuildConfig`; overridable in Settings |
| `include_api_key` | `false` | Set `true` + `AWWAL_GATEWAY_API_KEY` secret to bake key (trusted devices only) |
| `publish_release` | `false` | Manual runs artifact-only unless `true` |

Optional repo secret: `AWWAL_GATEWAY_API_KEY` (only when `include_api_key=true`).

---

## Testing Guide

### A. Web console (fastest for SDUI / mocks)

1. Start gateway:
   ```bash
   cd gateway-orchestrator && npm start
   ```
2. Open [http://localhost:3000/](http://localhost:3000/)
3. Try keywords (`itinerary`, `email`, `budget`) and `help me find a flight`.

In production (`NODE_ENV=production`), mock agents are off unless `ENABLE_MOCK_AGENTS=true`.

### B. Terminal verification (`./test.sh`)

```bash
cd gateway-orchestrator && npm start   # separate terminal
export GATEWAY_API_KEY=your-local-or-vps-key   # required for SSE/agents checks
./test.sh
./test.sh --open    # opens web console after checks
./test.sh --emulator-smoke   # prints Android visual checklist
```

Checks: gateway health, bounded SSE sample, greeting sanity, `/api/agents`, action route, Android Gradle wrapper.

Gateway unit tests:

```bash
cd gateway-orchestrator && npm test
```

Android unit tests:

```bash
cd android-client-shell && ./gradlew testDevDebug
```

Full Android verification used by the current refactor:

```bash
cd android-client-shell && ./gradlew testDevDebug lintDevDebug assembleStagingDebug --no-daemon
```

### C. Android emulator / device smoke

Prerequisites: JDK 17+, Android SDK, `adb`.

**Dev flavor (local gateway mocks):**

```bash
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$ANDROID_HOME/platform-tools:$PATH"

cd android-client-shell && ./gradlew assembleDevDebug
adb install -r build/outputs/apk/dev/debug/AwwalAndroidClient-dev-debug.apk
adb shell am start -n com.universal.messenger.dev/com.universal.messenger.MainActivity
```

**Staging flavor (Khanect / production gateway):**

```bash
# Download official release APK or build locally:
./gradlew assembleStagingDebug -Pawwal.gateway.url=https://awwal.khanect.com
# If INSTALL_FAILED_UPDATE_INCOMPATIBLE (signature mismatch), uninstall first:
adb uninstall com.universal.messenger.staging
adb install build/outputs/apk/staging/debug/AwwalAndroidClient-staging-debug.apk
adb shell am start -n com.universal.messenger.staging/com.universal.messenger.MainActivity
```

Fresh staging install wipes local Room/prefs — re-run setup wizard (gateway URL + key, **Add Hermes**).

Visual checklist (do not claim pass without a real device/emulator):

- Dock: Home / Agents / Settings; chat hides dock until back
- Onboarding wizard + Settings gateway fields + Production Readiness Hub
- Home inbox search, pin, archive; long-press message copy/retry/delete
- Command palette (manifest slash commands); share-into-Awwal + conversation export
- Agent switch clears transient state
- Streaming, thoughts, gateway media upload request, SDUI prompts, action approval sheet
- Photo Picker / SAF / share attachments create `POST /api/chat/requests` before SSE
- Voice recording attaches an `.m4a` file; do real-device QA for audio recording
- Offline / error placeholders; local notification on queued retry

---

## Production Deploy (Khanect VPS)

```bash
SKIP_DNS=1 DEPLOY_HOST=root@194.164.149.3 ./scripts/bootstrap-khanect-vps.sh
```

On VPS after sync:

```bash
# Wire Hermes upstream key from container env
grep API_SERVER_KEY /opt/hermes/data/.env
sudo nano /etc/awwal/gateway.env   # HERMES_UPSTREAM_KEY=...
sudo systemctl restart awwal-gateway

# Configure Hermes inference provider (one-time)
docker exec -it hermes hermes setup
# or: docker exec -it hermes hermes setup model
```

Verify:

```bash
curl -s https://awwal.khanect.com/
curl -s -H "Authorization: Bearer $GATEWAY_API_KEY" \
  https://awwal.khanect.com/api/setup/discover
```

HTTPS on Khanect uses **Caddy** → `127.0.0.1:3000`. Bootstrap may warn about nginx/certbot; ignore if Caddy already serves the domain.

---

## Premium Features (Android)

### 1. Scroll & motion
- Glassmorphic header alpha on scroll
- Bubble/card entry transitions
- Return-to-bottom FAB on scroll-up
- Adaptive tablet width on Home (`AdaptiveContentWidth`)

### 2. Multi-modal attachments & share
- Animated preview strip above input
- Photo Picker, SAF documents, share-into-Awwal (`ACTION_SEND`)
- Foreground-only voice recording to `.m4a`
- Bounded gateway upload via `POST /api/chat/requests`; SSE response continues through `/api/chat/stream?requestId=…`
- Share conversation export

### 3. SDUI widgets
- `map_itinerary`, `gmail_list`, `expense_chart`
- Google Workspace mock cards (`help me find a flight`)
- Action approval sheet before destructive card actions

### 4. Agent hub & persistence
- Hermes / OpenClaw catalog; future agents can still register through gateway manifests
- Per-agent Room v6 timelines with session rename, pin, archive, delete
- **Add Hermes** via gateway (no bridge key on phone)
- Gateway access key encrypted with Android Keystore (`KeystoreSecretStore`)

### 5. Inbox & commands
- Home search + All/Pinned/Archived filters with row menus
- Command palette with manifest-driven slash commands and args
- Long-press message menu: copy, retry failed sends, delete

### 6. Production readiness (shipped)
- **Production Readiness Hub** in Settings — 27-feature map (free-only profile) with guided actions
- **Gateway health card** — discover bridge/upstream status (Settings + onboarding step 2)
- Message delivery status (`sending` / `sent` / `failed` / `queued` / `attachment_failed`) + WorkManager retry + local notifications
- Attachment upload failures use `attachment_failed` and are not auto-retried because Android `content://` URIs and recorded voice files are not durably persisted for background resend.
- Gateway media upload readiness reflects real request API support; dev mock fallback is shown as in-progress
- Diagnostics export (redacted) and gateway audit event list (250-event cap)
- QR setup scanner (CameraX + ML Kit)

### 7. Remaining roadmap
- Durable audit retention, release signing (prod keystore), agent health/details screen
- FCM / Crashlytics / Play Store — skipped on free-only profile
- See `docs/production-readiness-plan.md` for phased details

---

## Troubleshooting

| Symptom | Check |
|---------|--------|
| `./test.sh` SSE/agents FAIL | Set `GATEWAY_API_KEY`; gateway must require auth in staging/prod |
| Phone cannot chat | Settings → URL + key saved? Agents → Hermes connected? Readiness Hub for blockers |
| Attachment upload fails | Check gateway auth, agent capabilities (`images`, `files`, `audio`), and `AWWAL_MAX_ATTACHMENT_BYTES` |
| Attachment says `reattach to resend` | The original media bytes were not persisted for retry; attach the file or record voice again |
| Voice attachment missing | Grant microphone permission, record on a real device, then verify the `.m4a` appears in the attachment strip |
| Gateway `upstreamHealthy: false` | `HERMES_UPSTREAM_KEY`, Hermes container on `:8642` |
| Hermes silent / errors | `docker exec hermes hermes status` — provider OAuth/API key |
| No dock / no Settings | Exit chat with ← back; wizard may be overlaying |
| `/setup` 404 | Deploy latest gateway: `./scripts/bootstrap-khanect-vps.sh` |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | Uninstall old package (`adb uninstall com.universal.messenger.staging`) then reinstall release APK |
| Fresh install, empty inbox | Expected — complete setup wizard; gateway key + **Add Hermes** |
| GitHub Latest shows old version | Newest `v*-staging` tag must not be `prerelease`; workflow sets `prerelease: false` |

---

## Current Status Notes

- **Repo:** `MohsinMMK/awwal` on GitHub; CI runs gateway + Android tests on `main`.
- **Latest GitHub release:** `v1.0.7-staging` is published and marked Latest. It was built from commit `8a06654` by `.github/workflows/android-release.yml`.
- **Local Android version:** `1.0.7` (`versionCode=7`) — Material 3 Expressive alpha wrappers, inbox search/pin/archive, command palette, Production Readiness Hub, local notifications, Photo Picker/SAF/share/voice gateway upload, long-press message menu, Keystore key encryption.
- **Khanect VPS:** Gateway live at `https://awwal.khanect.com`; Hermes wired; provider configured per operator.
- **Mobile onboarding:** Shipped in app + gateway setup APIs; wizard supports QR scan, paste, and deep links → **Add Hermes** or Settings manual fallback; onboarding step 2 shows gateway discover health. Phone setup stays gateway-first; bridge/upstream secrets remain server-side.
- **Gateway media path:** Android encodes selected/recorded media with `GatewayAttachmentEncoder`, creates `/api/chat/requests`, then streams `/api/chat/stream?requestId=…`. Gateway forwards attachment context to bridge POST `/stream`.
- **Production roadmap:** Phase 0–2 largely complete on free-only profile; remaining: durable audit retention, release signing, agent health screen. FCM/Crashlytics/Play Store intentionally skipped — see `docs/production-readiness-plan.md`.
- **Taskplane archive:** `taskplane-tasks/` holds completed MVP scaffolding history only; use `agents.md` for current guidance.
- **QA:** Run `./test.sh` with `GATEWAY_API_KEY` for honest PASS/FAIL; run Android `testDevDebug lintDevDebug assembleStagingDebug`; human device smoke is still required for visual/audio sign-off. Verify release APK checksum with attached `.sha256` when installing from GitHub.
