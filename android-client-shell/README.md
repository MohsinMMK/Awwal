# Awwal Android Client

Native mobile-first Jetpack Compose app for **Awwal** (A-W-W-A-L). Hermes/OpenClaw are optional agents connected through the gateway, not the app name.

- Package: `com.universal.messenger`
- Version: `1.2.1` (`versionCode = 35`): the 23 features in [`../docs/features/README.md`](../docs/features/README.md) plus the Material 3 Expressive header and inset fixes ([`../docs/history/release-readiness-1.2.1.md`](../docs/history/release-readiness-1.2.1.md)); previous published APK [`v1.2.0`](https://github.com/MohsinMMK/awwal/releases/tag/v1.2.0) (2026-11-04); source of truth: `build.gradle.kts`; keep in lockstep with `agents.md` on every bump
- Min SDK: 26
- Target/compile SDK: 37
- Root Gradle project is application module; benchmark producer is `:benchmark`.
- Stable sideload updates: [`../docs/android-self-update.md`](../docs/android-self-update.md)
- No dev/staging/prod product flavors. Account onboarding selects the Gateway; QR/manual entry is Advanced recovery.
- APK base name: `AwwalAndroidClient`

## Build

```bash
./gradlew assembleDebug
./gradlew assembleDebug -Pawwal.gateway.url=https://awwal.khanect.com
./gradlew assembleRelease -Pawwal.gateway.url=https://awwal.khanect.com
# CI / production signing (fails if keystore credentials missing):
./gradlew assembleRelease -Pawwal.gateway.url=https://awwal.khanect.com -Pawwal.requireReleaseSigning=true
```

Outputs:

```text
build/outputs/apk/debug/AwwalAndroidClient-debug.apk
build/outputs/apk/release/AwwalAndroidClient-release.apk
```

Production distribution is a **signed release** APK on GitHub Releases (tag `v*` → workflow). See [`docs/android-apk-release-flow.md`](../docs/android-apk-release-flow.md).

## Current UI

- Home: search, All/Pinned/Archived filters, Room-backed conversation rows, centered empty state.
- One `NavigationSuiteScaffold` wraps the `NavHost`: Material 3 Expressive short navigation bar on compact windows, navigation rail on wider windows.
- Top-level destinations: Home, Agents, Settings, plus the setup FAB.
- Chat is separate typed destination, animates the navigation suite away, and uses `ListDetailPaneScaffold` for one-pane or inbox + detail presentation; app `NavHost` retains system/gesture Back ownership.
- Home, Agents, Settings, Vault and System status share adaptive readable-width behavior (`AdaptiveContentWidth`, at most 720dp from 600dp wide) and one header, `AwwalTopAppBar`: a pinned small `TopAppBar` with a bold `AwwalAppBarTitle` that carries heading semantics. Section headings use `AwwalSectionTitle` (titleMedium, primary, heading).
- Vault and System status open from Settings -> Advanced; neither is a top-level navigation destination. System status (`SystemStatus` route, navigation suite visible with Settings selected) renders `GET /api/system/status` (`gateway:read`), with pull to refresh and a Refresh action.
- Home rows have swipe actions: start → end toggles Pin/Unpin, and end → start archives or unarchives. Undo is in a Snackbar, and every swipe has an equivalent accessibility custom action.
- Home and Agents support pull to refresh (the Expressive `LoadingIndicator`) plus a Refresh button.
- Agents: a segmented list with the default agent first. A row opens a details sheet with status, capabilities, commands and health, plus default agent, local alias and operator-only remove. Aliases and the default agent are phone-local DataStore (`awwal_agent_preferences`), per gateway configuration.
- Settings > Appearance: theme System/Light/Dark and optional dynamic color (Android 12+).
- Chat:
  - Agent replies render Markdown (a CommonMark subset); user bubbles render plain text with links.
  - In-conversation search (`AppBarWithSearch`) with find navigation.
  - Edit your last message or regenerate the last reply (Hermes rewind; shown only when the agent reports `runtimeCapabilities.rewind`).
  - The composer is the state-based `TextField(state)` with a Markdown formatting toolbar (`HorizontalFloatingToolbar`) while focused.
  - Voice typing (mic toggle, in-context `RECORD_AUDIO` request) and Read aloud / Voice mode (text-to-speech; Chat options → Voice).
  - Rich input (gated): keyboard images, paste and drag-and-drop become attachment chips once the agent accepts image attachments (currently off).
- Setup sheet: Sign in -> Add VPS/Connect -> Install -> Verify -> Chat. QR, setup-link paste and manual URL entry live under Advanced local recovery.
- Setup header adapts to Hermes/OpenClaw and can copy AI-assisted VPS setup brief.

## Material 3 Expressive Contract

- `UniversalMessengerTheme` is the only root Material Expressive theme owner.
- Use official components before custom layout: `NavigationSuiteScaffold`, `SegmentedListItem` + `ListItemDefaults.segmentedShapes`, `ListItem(onClick)`, clickable `Surface`, `LoadingIndicator`, FABs, chips, menus, sheets.
- Colors come from `MaterialTheme.colorScheme`: branded light/dark schemes in `ui/theme/Theme.kt` by default. The optional Material You dynamic scheme on Android 12+ is chosen in Settings > Appearance. Success and warning tokens stay branded. Shapes and typography use the Material 3 Expressive defaults.
- `LocalAwwalTokens.current` provides only spacing and success/warning semantic colors; error states use `colorScheme.error*`.
- Icons are Material Symbols (Rounded) vector drawables in `res/drawable/ic_*.xml`, exposed through `AwwalIcons`. Add new symbols from [fonts.google.com/icons](https://fonts.google.com/icons); do not add `material-icons-extended`.
- Core transitions consume `MaterialTheme.motionScheme`.
- Action-looking controls must perform an action; metadata uses non-interactive status surfaces.
- Agent removal requires confirmation. Empty-chat suggestions send through the normal validated message path.
- Insets: `AdaptiveContentWidth` applies and consumes the horizontal safe-drawing inset once, so headers and content share one edge; the setup FAB applies its own horizontal inset. Pass the shell's bottom padding as list `contentPadding` (`awwalTabListPadding(bottomPadding)`), never layout padding. Do not size content with `fillParentMaxHeight`/`fillMaxHeight` fractions; they clip on short landscape windows.
- Top-level destinations live in the navigation suite and are never a `TabRow`. For in-screen choices use `PrimaryTabRow`/`SecondaryTabRow` (peer views), connected `ButtonGroup`/`ToggleButton` or segmented buttons (single choice) and `FilterChip` (combinable filters).
- Full surface-by-surface guide, inset map and latest audit: [`docs/material3-expressive-ui-guide.md`](../docs/material3-expressive-ui-guide.md).
- Verify light/dark contrast, TalkBack state announcements, 200% font scale, and runtime window resizing.

## Capabilities

- Room-backed conversations, inbox summaries, read state, and per-agent runtime capability model (schema 11, gateway-scoped)
- Keystore-encrypted gateway key storage
- Setup QR/deep-link parsing and CameraX + ML Kit scanning
- Ktor SSE streaming through gateway
- Photo Picker, SAF, Sharesheet, voice attachment UI
- Conversation notifications (`MessagingStyle`, direct reply, Mark as read, approval alerts on their own channel) for runs started on this device; real unread badges
- Launcher shortcuts (static New chat plus up to 3 recent conversations), Direct Share targets for Hermes conversations, and pinned conversation shortcuts (Home row → Add to Home screen)
- "Awwal chats" home-screen widget (Jetpack Glance 1.2.0) with recent conversations and New chat; Settings → Chat → Show message previews in widget
- WorkManager retry, which now honors `Retry-After`
- Agent command sheet, SDUI actions, and native approval dialog
- Run-aware stop when connected agent advertises `runStop`
- Capability-gated attachment upload; unsupported connected uploads fail visibly
- Diagnostics export and Production Readiness Hub

## Connection Resilience

- **Resume:** when a stream drops mid-answer, the client reconnects with `Last-Event-ID` and continues from the exact frame, never submitting the prompt twice. Limits: 6 attempts per drop, a 1–30 s delay clamp and a 110 s window. Waiting for a network does not spend attempts, and a default-network change reconnects at once. A `204` (`gap`/`expired`/`unknown`), `400 LAST_EVENT_ID_INVALID` or an exhausted budget hands over to run-status and history reconciliation. A `422 CLIENT_REQUEST_ID_CONFLICT` marks the message failed. Legacy gateways without `id:` frames behave as before (no automatic reconnect).
- **Cooldown:** a `429` (or a `503` with a wait) disables Send with a draining `CircularWavyProgressIndicator` and a countdown line. The draft is kept, and the message stays queued for `AgentRetryWorker`, which never sends before the `Retry-After` deadline. An exhausted `RateLimit` item starts the cooldown proactively. Background GETs retry automatically when the wait is 10 s or less (at most twice). POST/DELETE are never retried automatically.
- **Banner:** Home and Chat show a connection banner for offline, no internet, captive portal, gateway unreachable (with Retry) and needs reconnect (opens setup). The show debounce is 1.5 s and the regain throttle 5 s. When the network returns, the client re-probes the gateway, resumes a persisted `RECONNECTING` run, and lets queued work run under WorkManager's `CONNECTED` constraint. It also re-probes on app start/foreground. There is no periodic polling.

## Navigation Contract

Source of truth:

```text
src/main/java/com/universal/messenger/ui/navigation/AwwalNavigation.kt
```

Routes: Home, Agents, Settings, Vault, SystemStatus, Chat (`agentId`, optional `sessionId`).

Rules:

- `NavHost` owns system/gesture Back. Do not add root `BackHandler` to `MainActivity`.
- Toolbar Up calls `navigateUp()`.
- Home -> Chat -> Back returns Home.
- Agents -> Chat -> Back returns Agents.
- Root Back delegates to Android and exits to launcher.
- Chat-to-Chat agent/session changes replace current Chat entry.
- Hermes inbox rows synchronize stored sessions from Awwal, Telegram, desktop, and other user-facing Hermes sources. The source badge identifies each origin; external sessions can be resumed but not deleted from Awwal.
- Hermes slash commands and argument suggestions come from the Gateway's live native catalog. New/resume/session-changing results are handled as typed actions rather than English prompts.
- Navigation suite is visible on Home/Agents/Settings/Vault/SystemStatus and hidden on Chat.
- Top-level navigation uses `popUpTo(start)`, state save/restore, and `launchSingleTop`.
- Incoming share payload is consumed only after target Hermes route and active identity stabilize.
- Chat overlays consume Back before Chat destination pops.
- Route arguments contain stable IDs only; ViewModel/Room reload state.

Regression tests:

```text
src/androidTest/java/com/universal/messenger/ui/navigation/AwwalNavigationInstrumentedTest.kt
```

## Permissions and Manifest

- `INTERNET`, `ACCESS_NETWORK_STATE` (connectivity banner), `CAMERA` (QR), `POST_NOTIFICATIONS`, `REQUEST_INSTALL_PACKAGES` and `UPDATE_PACKAGES_WITHOUT_USER_ACTION` (self-update), and `RECORD_AUDIO`. `RECORD_AUDIO` is requested in context only when the mic is tapped. Audio is handled by the device speech service, and Awwal stores no audio.
- `android.hardware.camera` and `android.hardware.microphone` are `required="false"`.
- A single `<queries>` block declares `android.speech.RecognitionService`, `android.speech.action.RECOGNIZE_SPEECH` and `android.intent.action.TTS_SERVICE`. Other features must merge into it.
- `MainActivity` carries `android.app.shortcuts` (`@xml/shortcuts`). Receivers: `UpdateInstallReceiver`, `ConversationActionReceiver` (notification reply / mark read) and `AwwalConversationsWidgetReceiver` (Glance widget).
- Voice (`awwal_voice_settings`), appearance, agent preferences, cooldown and system-surface DataStores are not backed up (`allowBackup=false`).
- Speech stops on activity recreation (rotation), because text-to-speech is shut down and recreated.

## State and Startup

- `MainActivity` uses `collectAsStateWithLifecycle()`.
- `ReportDrawnWhen` waits for `ChatUiState.initialContentLoaded` from first Room inbox emission.
- Gateway URL and API-key flows combine into one credential pair before initial health/discovery refresh.
- Gateway remains source of runtime capability truth.
- Measure before performance refactors; debug-emulator timings are diagnostic only.

## Performance

Macrobenchmark and Baseline Profile producer:

```text
benchmark/
src/release/generated/baselineProfiles/baseline-prof.txt
src/release/generated/baselineProfiles/startup-prof.txt
```

```bash
./gradlew generateBaselineProfile --no-daemon
./gradlew :benchmark:assembleBenchmarkRelease --no-daemon
```

See [`benchmark/README.md`](benchmark/README.md) for physical-device startup/frame commands and emulator caveats.

`androidx.baselineprofile` uses stable `1.5.0` with AGP `9.5.0` and Gradle `9.8.2`. Dependency versions live in `gradle/libs.versions.toml`; configuration and build caches are enabled in `gradle.properties`.

## Test

```bash
./gradlew testDebug lintDebug assembleDebug assembleRelease --no-daemon
./gradlew connectedDebugAndroidTest --no-daemon
```

Install and launch:

```bash
adb install -r build/outputs/apk/debug/AwwalAndroidClient-debug.apk
adb shell am start -n com.universal.messenger/com.universal.messenger.MainActivity
```

Visual smoke must cover navigation bar/rail visibility, Home/Agents Chat Back origin, root Back, compact/expanded list-detail behavior, runtime resize, light/dark contrast, TalkBack, 200% font scale, setup, streaming, approvals, destructive confirmation, prompt suggestions, run stop, and unsupported attachment failure.

1.2.0 device checks. The per-feature steps are in each doc under [`../docs/features/`](../docs/features/README.md):

- Airplane mode mid-answer: "Waiting for network…", then the answer continues without duplicate text. The offline banner clears on reconnect.
- Burst sends until `429`: the Send cooldown counts down, and the queued message goes out after the wait.
- Notification reply and Mark as read; tapping a notification opens that conversation.
- Launcher New chat / conversation shortcuts, Direct Share and pinned shortcuts.
- The widget: a row tap, New chat, and the preview setting.
- Voice typing (permission rationale, on-device preference), Read aloud and Voice mode with TalkBack.
- Edit last message / regenerate against a staging Hermes, and in-conversation search.
- Swipe actions with TalkBack custom actions, pull to refresh, the Agents details sheet, Appearance (theme and dynamic color) and System status.
- Rich content: temporarily set `canPickPhoto = true` in `ChatIntegrationRoute` (local debug build only), then try a Gboard GIF, paste and drag-and-drop.
