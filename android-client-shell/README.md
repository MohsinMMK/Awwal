# Awwal Android Client

Native mobile-first Jetpack Compose app for Awwal.

- Package: `com.universal.messenger`
- Version: `1.0.25` (`versionCode = 25`)
- Min SDK: 26
- Target/compile SDK: 37
- Root Gradle project is application module; benchmark producer is `:benchmark`.
- No dev/staging/prod product flavors. Setup QR/link or Settings selects gateway.

## Build

```bash
./gradlew assembleDebug
./gradlew assembleDebug -Pawwal.gateway.url=https://awwal.khanect.com
./gradlew assembleRelease
```

Outputs:

```text
build/outputs/apk/debug/AwwalAndroidClient-debug.apk
build/outputs/apk/release/AwwalAndroidClient-release.apk
```

## Current UI

- Home: search, All/Pinned/Archived filters, Room-backed conversation rows, centered empty state.
- Compact top-level screens use Material 3 Expressive floating dock.
- Dock: Home, Agents, Settings, plus setup action.
- Chat is separate typed destination and hides dock.
- Vault opens from Settings -> Advanced; it is not a dock destination.
- Setup sheet: Agent -> QR -> Verify -> Chat, with website, QR scan, and paste fallback.
- Setup header adapts to Hermes/OpenClaw and can copy AI-assisted VPS setup brief.

## Capabilities

- Room-backed conversations, inbox summaries, and per-agent runtime capability model (schema 7)
- Keystore-encrypted gateway key storage
- Setup QR/deep-link parsing and CameraX + ML Kit scanning
- Ktor SSE streaming through gateway
- Photo Picker, SAF, Sharesheet, voice attachment UI
- Local notifications and WorkManager retry
- Command palette, SDUI actions, and native approval dialog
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
- Dock is visible on Home/Agents/Settings/Vault and hidden on Chat.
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

`androidx.baselineprofile` uses `1.5.0-alpha07` because stable `1.4.1` does not recognize AGP 9.2 application modules.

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

Visual smoke must cover dock visibility, Home/Agents Chat Back origin, root Back, setup, streaming, approvals, run stop, and unsupported attachment failure.
