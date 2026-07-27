# Awwal Project Manual

**Repository:** [github.com/MohsinMMK/awwal](https://github.com/MohsinMMK/awwal) (private)

Awwal is a mobile-first AI agent messaging system:

- Android Jetpack Compose app: `android-client-shell`
- Express + SSE gateway: `gateway-orchestrator`
- Server-side Hermes bridge and optional OpenClaw bridge
- Production gateway: `https://awwal.khanect.com`
- Production account/pairing control plane: `https://cloud.awwal.khanect.com`

Keep this file short and current. Detailed procedures belong in linked component docs.

## Product identity (read first)

| Item | Value |
| --- | --- |
| App / product name | **Awwal** (spelling **A-W-W-A-L**) |
| Package / `applicationId` | `com.universal.messenger` (stable; do not rename without explicit migration) |
| Gradle / APK base name | `AwwalAndroidClient` |
| Android version source of truth | `android-client-shell/build.gradle.kts` (`versionCode`, `versionName`) |
| Current verified version | **versionName = 1.1.4** · **versionCode = 30** (must match Gradle in the same commit) |
| Product flavors | **None**. Debug vs release is build type only. Gateway is selected at runtime. |

**Not the app name:**

- **Hermes** — optional connected agent / server-side bridge (`/agents/hermes`), not the mobile product.
- **OpenClaw** — optional second agent bridge.
- **Universal Messenger** — historical package/theme naming only; user-facing brand is Awwal.

**Do not implement from (historical / local only):**

- Old Git history containing the removed `taskplane-tasks/` Hermes Android MVP archive.
- `android-client-shell/build/` — local build outputs; never source of architecture.
- Old GitHub tags `v*-staging` and pre-production `*-debug.apk` release assets.
- Residual design-system symbols still named `Hermes*` / `LocalHermesTokens` (legacy code names; product is Awwal). Prefer `Awwal*` wrappers for new UI. Do not reintroduce Hermes as app brand.

### Version bump checklist (same commit as Gradle)

1. `android-client-shell/build.gradle.kts` — bump **both** `versionCode` and `versionName`
2. This file — “Current verified version” row above
3. `android-client-shell/README.md` — version bullet
4. Optional new snapshot only: `docs/release-readiness-X.Y.Z.md` (never rewrite older snapshots)
5. Production publish: tag `v{versionName}` → [`.github/workflows/android-release.yml`](.github/workflows/android-release.yml) (see [`docs/android-apk-release-flow.md`](docs/android-apk-release-flow.md))
6. **Do not** couple gateway `package.json` version to Android
7. **Do not** invent a version only in docs or chat

### Naming rules for agents

| Say | Mean |
| --- | --- |
| Awwal | The mobile app and product |
| Hermes | Connected agent / bridge behind the gateway |
| OpenClaw | Optional second agent bridge |
| AwwalAndroidClient | Gradle project / APK file base name |

## Agent Operating Rules

- Treat requests as goals: clarify only when blocked; inspect, plan, edit, test, report.
- One lead agent owns final repository changes. Avoid concurrent writers in same working tree.
- Delegate research/review when useful; lead independently verifies results.
- Report concise: outcome, files, tests, blockers, residual risks.
- Preserve unrelated uncommitted work. Never overwrite or revert it without operator approval.
- Read existing implementation before changing architecture.
- Measure performance before optimizing. Debug-emulator timing is diagnostic only.
- Never commit, print, or delegate secrets.
- Detailed cmux/Grok workflow: [`docs/agent-delegation.md`](docs/agent-delegation.md).

## Architecture

```mermaid
flowchart LR
  Phone["Android\ncom.universal.messenger"]
  Cloud["Awwal Cloud\nidentity + enrollment only"]
  Gateway["Awwal Gateway\nHTTPS + SSE"]
  HermesRPC["Hermes native RPC\nshared loopback :9119"]
  Hermes["Hermes messaging gateway\nprivate :8642"]
  OpenClaw["OpenClaw\n127.0.0.1:18789"]

  Phone -.->|"sign in + 60s pairing grant"| Cloud
  Cloud -.->|"signed grant + minimal status"| Gateway
  Phone -->|"scoped device token"| Gateway
  Gateway -->|"JSON-RPC sessions + commands"| HermesRPC
  HermesRPC <-->|"shared state"| Hermes
  Gateway -.->|"optional bridge"| OpenClaw
```

| Layer | Responsibility | Phone secrets |
| --- | --- | --- |
| Android | Chat UI, account setup, inbox, settings, diagnostics | Cloud session + scoped Gateway device token |
| Awwal Cloud | Identity, enrollment, signed pairing grants, coarse status | Never receives chat or Gateway/Hermes secrets |
| Gateway | Auth, SSE, actions, agents, setup, bridges | Bridge/upstream keys stay here |
| Hermes/OpenClaw | Inference and tools behind gateway | Never exposed to phone |

## Repository Map

```text
android-client-shell/           Root Android application module (Awwal)
android-client-shell/benchmark/ Macrobenchmark + Baseline Profile producer
gateway-orchestrator/           Express gateway and agent bridges
cloud-control-plane/            Account, enrollment, pairing grants, installer and CLI
deploy/                         Legacy service examples and current Caddy assets
deploy/khanect/                 Production VPS configuration and phone connect guide
docs/                           Release, readiness, contracts, delegation
scripts/                        Deployment, release, and smoke helpers
.github/workflows/              CI and Android release workflow
test.sh                         Local gateway + Android scaffold verification
graphify-out/                   Local agent knowledge graph (gitignored)
```

### Graphify (local agent map)

- Outputs live under `graphify-out/` (gitignored; **not** source of truth over code or this manual).
- After large refactors: `graphify update .` from repo root (no API cost for code update).
- Query: `graphify query "..."`, `graphify explain "..."`, `graphify path A B`.
- Prefer product hubs (`ChatViewModel`, `AwwalAppShell`, gateway) over historical task communities.

Authoritative component docs:

- Android: [`android-client-shell/README.md`](android-client-shell/README.md)
- Performance: [`android-client-shell/benchmark/README.md`](android-client-shell/benchmark/README.md)
- Gateway/API/env: [`gateway-orchestrator/README.md`](gateway-orchestrator/README.md)
- Cloud/enrollment/installer: [`cloud-control-plane/README.md`](cloud-control-plane/README.md)
- Khanect deploy/pairing: [`deploy/khanect/ANDROID_CONNECT.md`](deploy/khanect/ANDROID_CONNECT.md)
- APK release flow: [`docs/android-apk-release-flow.md`](docs/android-apk-release-flow.md)
- Sideload update flow: [`docs/android-self-update.md`](docs/android-self-update.md)
- Native Hermes sessions and commands: [`docs/native-hermes-integration.md`](docs/native-hermes-integration.md)
- Attachment contract: [`docs/hermes-attachment-upload-contract.md`](docs/hermes-attachment-upload-contract.md)
- Readiness: [`docs/production-readiness-plan.md`](docs/production-readiness-plan.md)
- Graphify: [`docs/graphify.md`](docs/graphify.md)

### Official framework references

Use these primary sources before changing framework behavior or upgrading dependencies. Confirm the
repository's actual dependency version first; do not add guidance for a framework that is not in the
current dependency graph. In particular, the current Gateway and Cloud web surfaces do **not** use React.

| Area | Official references |
| --- | --- |
| Android architecture | [Architecture recommendations](https://developer.android.com/topic/architecture/recommendations) · [Guide to app architecture](https://developer.android.com/topic/architecture) |
| Kotlin | [Coding conventions](https://kotlinlang.org/docs/coding-conventions.html) · [Coroutines](https://kotlinlang.org/docs/coroutines-guide.html) · [Serialization](https://github.com/Kotlin/kotlinx.serialization/blob/master/docs/serialization-guide.md) |
| Gradle / Android builds | [Dependency best practices](https://docs.gradle.org/current/userguide/best_practices_dependencies.html) · [Version catalogs](https://docs.gradle.org/current/userguide/version_catalogs.html) · [AGP Upgrade Assistant](https://developer.android.com/build/agp-upgrade-assistant) |
| Jetpack Compose | [Compose architecture](https://developer.android.com/develop/ui/compose/architecture) · [Performance](https://developer.android.com/develop/ui/compose/performance/bestpractices) · [Accessibility](https://developer.android.com/develop/ui/compose/accessibility) |
| Material 3 / adaptive UI | [Material 3 in Compose](https://developer.android.com/develop/ui/compose/designsystems/material3) · [Material 3 releases](https://developer.android.com/jetpack/androidx/releases/compose-material3) · [Adaptive layouts](https://developer.android.com/develop/ui/compose/layouts/adaptive) |
| Android navigation and state | [Navigation with Compose](https://developer.android.com/develop/ui/compose/navigation) · [Lifecycle-aware state collection](https://developer.android.com/develop/ui/compose/state) · [ViewModel](https://developer.android.com/topic/libraries/architecture/viewmodel) |
| Android data and background work | [Room](https://developer.android.com/training/data-storage/room) · [DataStore](https://developer.android.com/topic/libraries/architecture/datastore) · [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager) · [Android Keystore](https://developer.android.com/privacy-and-security/keystore) |
| Android identity and device APIs | [Credential Manager and Google sign-in](https://developer.android.com/identity/sign-in/credential-manager-siwg) · [Biometric authentication](https://developer.android.com/identity/sign-in/biometric-auth) · [CameraX](https://developer.android.com/media/camera/camerax) · [ML Kit barcode scanning](https://developers.google.com/ml-kit/vision/barcode-scanning/android) |
| Android networking and performance | [Ktor client](https://ktor.io/docs/client-create-and-configure.html) · [Ktor SSE](https://ktor.io/docs/client-server-sent-events.html) · [Baseline Profiles](https://developer.android.com/topic/performance/baselineprofiles/overview) · [Macrobenchmark](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview) · [R8 keep rules](https://developer.android.com/topic/performance/app-optimization/keep-rules-overview) |
| Node / Express | [Node.js 22 API](https://nodejs.org/docs/latest-v22.x/api/) · [Node test runner](https://nodejs.org/docs/latest-v22.x/api/test.html) · [Express 5 migration](https://expressjs.com/en/guide/migrating-5/) · [Express security](https://expressjs.com/en/advanced/best-practice-security/) · [Express reliability](https://expressjs.com/en/advanced/best-practice-performance/) · [Graceful shutdown](https://expressjs.com/en/advanced/healthcheck-graceful-shutdown/) |
| Gateway protocols and storage | [Server-sent events](https://developer.mozilla.org/en-US/docs/Web/API/Server-sent_events/Using_server-sent_events) · [`ws`](https://github.com/websockets/ws) · [node-postgres pooling](https://node-postgres.com/features/pooling) · [PostgreSQL](https://www.postgresql.org/docs/current/) |
| Cloud auth and mail | [Google ID-token verification](https://developers.google.com/identity/sign-in/android/backend-auth) · [`jose`](https://github.com/panva/jose/blob/main/docs/README.md) · [Nodemailer SMTP](https://nodemailer.com/smtp) · [Helmet](https://helmetjs.github.io/) · [express-rate-limit](https://express-rate-limit.mintlify.app/overview) |
| Deployment and CI | [Docker Compose services](https://docs.docker.com/reference/compose-file/services/) · [Caddy reverse proxy](https://caddyserver.com/docs/caddyfile/directives/reverse_proxy) · [GitHub Actions for Node](https://docs.github.com/en/actions/automating-builds-and-tests/building-and-testing-nodejs) |

### Project agent skills

Project-scoped skills live in `.agents/skills/`. Use the matching skill before work in that area:

- `edge-to-edge` — Android system-bar and inset behavior.
- `camerax`, `android-intent-security` — camera/QR and Android intent security.
- `r8-analyzer` — release shrinker and keep-rule analysis.
- `security-best-practices` — security-focused implementation reviews.

The Android skills come from the official
[`android/skills`](https://github.com/android/skills) catalog. Skills guide execution but never override
this manual, current source code, or the official references above.

## Android Invariants

Identity and version: see **Product identity** above. Also:

```text
minSdk = 26
targetSdk = 37
```

No dev/staging/prod product flavors. Setup QR/link or Settings selects gateway.

### Navigation

Source of truth:

```text
android-client-shell/src/main/java/com/universal/messenger/ui/navigation/AwwalNavigation.kt
```

- Typed routes: Home, Agents, Settings, Vault, Chat (`agentId`, optional `sessionId`).
- `NavHost` owns system/gesture Back. Do not add root `BackHandler` to `MainActivity`.
- Toolbar Up uses `navigateUp()`; never hard-code Chat Back to Home.
- Home -> Chat -> Back returns Home. Agents -> Chat -> Back returns Agents.
- Root Back delegates to Android and exits to launcher.
- Chat agent/session changes replace current Chat entry; no nested Chat history.
- Dock visible on Home/Agents/Settings/Vault; hidden on Chat.
- Incoming shares are consumed only after target Hermes route and active identity stabilize.
- Chat-local overlays consume Back before Chat destination pops.
- Route arguments contain stable IDs only; ViewModel/Room reload domain state.

Regression tests:

```text
android-client-shell/src/androidTest/java/com/universal/messenger/ui/navigation/AwwalNavigationInstrumentedTest.kt
```

### State, Runtime Truth, and Startup

- `MainActivity` collects `ChatViewModel.uiState` with `collectAsStateWithLifecycle()`.
- `ReportDrawnWhen` waits for initial Room inbox readiness through `initialContentLoaded`.
- Gateway URL/API-key flows combine before initial health/discovery refresh.
- Gateway owns runtime capability truth. Do not infer unsupported client capabilities.
- Hermes stored session IDs are canonical on the phone; transient TUI live-session IDs remain Gateway-internal.
- Connected Hermes chat and commands use the native TUI Gateway RPC contract. Do not restore prompt-only `/v1/runs` chat or hard-coded Hermes command catalogs.
- Connected attachment uploads are capability-gated; never restore fake OCR behavior.
- Bridge/upstream keys must never enter Android storage, responses, logs, or setup QR payloads.

### Current Mobile Surface

- Dock tabs: Home, Agents, Settings; `+` opens guided setup.
- Compact windows use the Material 3 Expressive floating dock; larger windows use `NavigationSuiteScaffold`.
- Home has search, All/Pinned/Archived filters, Room conversation rows, empty state.
- Chat uses `ListDetailPaneScaffold`: one pane on compact windows, inbox + detail when space permits. App `NavHost`—not pane navigator—owns system/gesture Back so Chat returns to its route origin. Dock remains hidden in Chat.
- Hermes conversations use stored Hermes session IDs, synchronize native history into Room, show source badges, and discover commands/completions from the live Hermes catalog.
- Agents, Settings, and Vault share the adaptive readable-width wrapper.
- Vault opens from Settings -> Advanced.
- Setup flow: Sign in -> Add VPS/Connect -> Install -> Verify -> Chat. QR/manual key setup is Advanced recovery only.
- Chat supports SSE activity frames, approvals, commands, run stop, attachments, retry, and sharing.

### Material 3 Expressive UI

- Root theme is `UniversalMessengerTheme` in `ui/theme/Theme.kt`. Do not nest an unconfigured `MaterialExpressiveTheme`; it can reset brand, dark-mode, type, shape, and motion roles.
- Use `MaterialTheme.colorScheme` or `LocalHermesTokens.current` inside composables. Never use static light `HermesAppTokens` for runtime colors.
- Consume `MaterialTheme.motionScheme`; do not scatter duration/easing literals for normal transitions.
- Expressive/experimental APIs stay behind app-owned wrappers such as `AwwalExpressiveFloatingDock`.
- Metadata must not use clickable chips with empty handlers. Destructive actions require explicit confirmation or undo.
- Maintain 48dp interaction targets, semantic state descriptions, WCAG AA contrast, font-scale resilience, and light/dark parity.

## Gateway Invariants

- Android phone contract lives under `/api/setup`, `/api/chat`, `/api/agents`, `/api/vault`, and `/api/audit`.
- Trusted-origin checks protect mutating agent/command routes where documented.
- `/`, `/setup`, `/admin`, mobile bundle, claims, and mock-agent surfaces are operator/development concerns, not phone contract by default.
- Hermes bridge mounts under `/agents/hermes` when enabled.
- Hermes chat requires the native TUI Gateway RPC WebSocket; its dashboard token and transient live session IDs never cross the phone boundary.
- OpenClaw bridge mounts under `/agents/openclaw` when enabled.
- Production/staging disable mock and development seeds by default.
- JSON file is default store; `DATABASE_URL` enables Postgres.
- Full routes and environment variables: [`gateway-orchestrator/README.md`](gateway-orchestrator/README.md).

## Essential Commands

### Gateway

```bash
cd gateway-orchestrator
npm test
npm start
```

### Android

```bash
cd android-client-shell
./gradlew testDebug lintDebug assembleDebug assembleRelease --no-daemon
./gradlew connectedDebugAndroidTest --no-daemon
```

APK outputs:

```text
android-client-shell/build/outputs/apk/debug/AwwalAndroidClient-debug.apk
android-client-shell/build/outputs/apk/release/AwwalAndroidClient-release.apk
```

Install and launch:

```bash
adb install -r build/outputs/apk/debug/AwwalAndroidClient-debug.apk
adb shell am start -n com.universal.messenger/com.universal.messenger.MainActivity
```

### Profiles and Benchmarks

```bash
cd android-client-shell
./gradlew generateBaselineProfile --no-daemon
./gradlew :benchmark:assembleBenchmarkRelease --no-daemon
```

- Generated profiles live under `src/release/generated/baselineProfiles/`.
- Release APK must contain `assets/dexopt/baseline.prof` and `baseline.profm`.
- Run release-grade Macrobenchmarks on physical hardware.
- Emulator suppression is smoke-only; never use emulator metrics as release gates.
- `androidx.baselineprofile` currently uses `1.5.0-alpha07` for AGP 9.2 compatibility.

### Full Local Smoke

```bash
cd gateway-orchestrator && npm start
cd ..
export GATEWAY_API_KEY=your-local-or-vps-key
./test.sh
```

## Production and Release

- Public gateway: `https://awwal.khanect.com`
- Public account/pairing control plane: `https://cloud.awwal.khanect.com` (invite-only Google sign-in for the current beta)
- Current Android release target: **Awwal 1.1.4** (`versionCode 30`); it adds native Hermes session continuity and command discovery and is published from tag `v1.1.4` after acceptance checks pass.
- VPS access: SSH alias `khanect-vps` as the `codex` operator
- SSH key: `~/.ssh/codex-hostinger-admin`
- Reverse proxy: Caddy on ports 80/443; Nginx is masked on the production VPS
- Runtime: canonical `awwal` Docker Compose project from the private `MohsinMMK/khanect-vps-infra` repository
- Deploy script: `DEPLOY_HOST=codex@khanect-vps ./scripts/bootstrap-khanect-vps.sh <full-git-sha>`
- Never commit `/etc/khanect/awwal.env` values or bake API keys into normal artifacts.
- Pairing/deployment commands: [`deploy/khanect/ANDROID_CONNECT.md`](deploy/khanect/ANDROID_CONNECT.md).
- GitHub production APK release: push `v*` tag matching `versionName` → `.github/workflows/android-release.yml` builds signed release APK and publishes a GitHub Release.
- Ordinary `main` pushes run CI only; they do not publish APKs. See [`docs/android-apk-release-flow.md`](docs/android-apk-release-flow.md).
- Existing owner flow: install Awwal, sign in with the Google account that owns the claimed VPS, then Awwal automatically exchanges a short-lived Cloud grant for a per-phone Gateway credential. No SSH, QR, domain entry, Gateway key, or Hermes key is needed.
- New VPS flow: sign in, choose **Add VPS**, and run the generated one-time command with `sudo`; the phone pairs automatically once Gateway and Hermes report ready.

## Required Smoke Checks

- Home empty state appears on clean install.
- Dock visible on Home/Agents/Settings and hidden in Chat.
- Home -> Chat -> toolbar Up restores Home dock.
- Agents -> Chat -> system/gesture Back restores Agents dock without finishing Activity.
- Home root Back exits to launcher.
- Chat session switch does not create nested Chat destination.
- Expanded window shows inbox + Chat detail; resizing preserves active agent/session and Back origin.
- Light and dark themes keep text, field focus, cards, status, and FAB contrast readable.
- TalkBack announces expandable activity state, gateway status, and actionable empty states; 200% font scale remains usable.
- Incoming shared content reaches composer before pending share clears.
- Account setup pairs a scoped per-device credential automatically; QR/paste recovery also issues a device credential, never the operator key.
- An owner signing in to an already claimed VPS pairs automatically and can stream `hi` from Hermes without entering a domain or secret.
- A Cloud outage never enters the already-paired phone → Gateway → Hermes chat/SSE path.
- Sending `hi` streams response or presents clear error.
- Runtime activity and approval frames render; approve/deny works.
- Unsupported attachments fail visibly without mock OCR/cards.

## Troubleshooting

| Symptom | Check |
| --- | --- |
| No dock | Current destination may be Chat or setup sheet covers root; Chat Back must restore origin dock |
| Empty state missing | Conversations exist; clear app data or archive/delete chats |
| Phone cannot chat | Active device credential, Gateway readiness and Hermes registration |
| Signed in but no VPS connects | Use the Google account that owns the claimed Gateway; a different account has no pairing grant |
| Setup QR rejected | Generate a new five-minute local recovery code with `sudo awwal pair --local` |
| `/setup` missing | Deploy current gateway |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | Uninstall `com.universal.messenger`, then reinstall |
| Gateway upstream unhealthy | Hermes key and service on `127.0.0.1:8642` |
| `./test.sh` auth failure | Export matching `GATEWAY_API_KEY` |
