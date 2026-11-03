# Awwal Android Client

Native mobile-first Jetpack Compose app for **Awwal** (A-W-W-A-L). Hermes/OpenClaw are optional agents connected through the gateway, not the app name.

- Package: `com.universal.messenger`
- Version: `1.1.7` (`versionCode = 33`) — current libraries, credential/session fixes, and regression coverage; unpublished build target; source of truth: `build.gradle.kts`; keep in lockstep with `agents.md` on every bump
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
- Home, Agents, Settings, and Vault use shared adaptive readable-width behavior.
- Vault opens from Settings -> Advanced; it is not a top-level navigation destination.
- Setup sheet: Sign in -> Add VPS/Connect -> Install -> Verify -> Chat. QR, setup-link paste and manual URL entry live under Advanced local recovery.
- Setup header adapts to Hermes/OpenClaw and can copy AI-assisted VPS setup brief.

## Material 3 Expressive Contract

- `UniversalMessengerTheme` is the only root Material Expressive theme owner.
- Use official components before custom layout: `NavigationSuiteScaffold`, `SegmentedListItem` + `ListItemDefaults.segmentedShapes`, `ListItem(onClick)`, clickable `Surface`, `LoadingIndicator`, FABs, chips, menus, sheets.
- Colors come from `MaterialTheme.colorScheme` (branded light/dark schemes in `ui/theme/Theme.kt`). Shapes and typography use the Material 3 Expressive defaults.
- `LocalAwwalTokens.current` provides only spacing and success/warning semantic colors; error states use `colorScheme.error*`.
- Icons are Material Symbols (Rounded) vector drawables in `res/drawable/ic_*.xml`, exposed through `AwwalIcons`. Add new symbols from [fonts.google.com/icons](https://fonts.google.com/icons); do not add `material-icons-extended`.
- Core transitions consume `MaterialTheme.motionScheme`.
- Action-looking controls must perform an action; metadata uses non-interactive status surfaces.
- Agent removal requires confirmation. Empty-chat suggestions send through the normal validated message path.
- Verify light/dark contrast, TalkBack state announcements, 200% font scale, and runtime window resizing.

## Capabilities

- Room-backed conversations, inbox summaries, and per-agent runtime capability model (schema 10, gateway-scoped)
- Keystore-encrypted gateway key storage
- Setup QR/deep-link parsing and CameraX + ML Kit scanning
- Ktor SSE streaming through gateway
- Photo Picker, SAF, Sharesheet, voice attachment UI
- Local notifications and WorkManager retry
- Agent command sheet, SDUI actions, and native approval dialog
- Run-aware stop when connected agent advertises `runStop`
- Capability-gated attachment upload; unsupported connected uploads fail visibly
- Diagnostics export and Production Readiness Hub

## Navigation Contract

Source of truth:

```text
src/main/java/com/universal/messenger/ui/navigation/AwwalNavigation.kt
```

Routes: Home, Agents, Settings, Vault, Chat (`agentId`, optional `sessionId`).

Rules:

- `NavHost` owns system/gesture Back. Do not add root `BackHandler` to `MainActivity`.
- Toolbar Up calls `navigateUp()`.
- Home -> Chat -> Back returns Home.
- Agents -> Chat -> Back returns Agents.
- Root Back delegates to Android and exits to launcher.
- Chat-to-Chat agent/session changes replace current Chat entry.
- Hermes inbox rows synchronize stored sessions from Awwal, Telegram, desktop, and other user-facing Hermes sources. The source badge identifies each origin; external sessions can be resumed but not deleted from Awwal.
- Hermes slash commands and argument suggestions come from the Gateway's live native catalog. New/resume/session-changing results are handled as typed actions rather than English prompts.
- Navigation suite is visible on Home/Agents/Settings/Vault and hidden on Chat.
- Top-level navigation uses `popUpTo(start)`, state save/restore, and `launchSingleTop`.
- Incoming share payload is consumed only after target Hermes route and active identity stabilize.
- Chat overlays consume Back before Chat destination pops.
- Route arguments contain stable IDs only; ViewModel/Room reload state.

Regression tests:

```text
src/androidTest/java/com/universal/messenger/ui/navigation/AwwalNavigationInstrumentedTest.kt
```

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
