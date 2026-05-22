# Universal Messenger (Hermes) - Project & Agents Manual

Welcome to the **Universal Messenger (Hermes)** system manual! This document outlines the project architecture, directory structure, features, and the easiest ways to test and run the entire system.

---

## 🚀 Overview

The Universal Messenger is a premium AI agent messaging platform featuring a high-performance native Android Jetpack Compose client (styled with an elegant midnight-dark Slate theme) and an Express-based Node.js SSE Gateway Orchestrator. 

It implements an offline-first **MVI (Model-View-Intent)** architecture with native Room database caching, interactive Server-Driven UI (SDUI) widgets, custom timeline scroll transitions, and multi-modal attachment previews.

---

## 📂 Codebase Architecture & Structure

```
├── agents.md                           # This file (Project Overview & Test Guide)
├── test.sh                             # [NEW] Single-step interactive testing shell script
├── gateway-orchestrator/               # Node.js SSE Gateway Server
│   ├── package.json                    # Declares Express, CORS, and googleapis dependencies
│   └── server.js                       # Express SSE router, Google Workspace OAuth, & widget streams
├── taskplane-tasks/                    # Tracked Taskplane task history and context
└── android-client-shell/               # Native Android Kotlin Codebase
    ├── build.gradle.kts                # Gradle configuration (Modern Compose Stack)
    ├── settings.gradle.kts             # Standalone Gradle settings for android-client-shell
    ├── gradle/libs.versions.toml       # Android/Kotlin/Compose dependency catalog
    ├── src/main/AndroidManifest.xml    # Launcher manifest for MainActivity
    └── src/main/java/com/universal/messenger/
        ├── MainActivity.kt             # Compose app entrypoint rendering ChatIntegrationRoute
        ├── db/                         # Room DB Persistence Layer
        │   ├── ChatMessageEntity.kt    # Timeline message cache and SDUI JSON serializer
        │   ├── ThoughtEntity.kt        # Collapsible thought pipeline log cache
        │   ├── ChatDao.kt              # Room DAO defining query flows and inserts
        │   └── UniversalMessengerDatabase.kt # DB configuration with migration
        ├── network/
        │   └── StreamProcessor.kt      # Ktor 3.0+ SSE streaming client
        ├── ui/
        │   ├── agents/                 # Adaptive agent picker catalog, compact chips, and profile-card selector
        │   ├── GenerativeUiRenderer.kt # Canvas map, charts, and email card SDUI renderers
        │   ├── CognitivePipeline.kt    # Activity timeline logs with pulse animations
        │   ├── ChatScreenPreview.kt    # Integrated preview entrypoint using ChatIntegrationRoute
        │   ├── chat/                   # Modular route, header, ordered timeline, bubble, input anchor, and state shell
        │   └── theme/
        │       ├── Color.kt            # Hermes Slate palette aliases
        │       ├── HermesTokens.kt     # Minimal-pro spacing, radius, border, surface, and motion tokens
        │       ├── Theme.kt            # Preview-safe Hermes Material theme wrapper
        │       └── Type.kt             # Typography scale for Compose surfaces
        └── viewmodel/
            └── ChatViewModel.kt        # MVI State Machine with room-persistent backing
```

---

## 🌟 Premium Features

### 1. Advanced Jetpack Compose Scroll Animations
- **Glassmorphic Header Alpha Transitions**: The `TopAppBar` shifts dynamically from solid obsidian to a translucent glassmorphic slate background with a sleek border glow upon scrolling.
- **Organic Entry Transitions**: Message bubbles, visual cards, and thinking logs slide up and fade in smoothly using a deceleration curve.
- **Return FAB Overlay**: A spring-supported scale-in Floating Action Button automatically appears when scrolling up, providing a smooth scroll back to the timeline's bottom on a single tap.

### 2. Multi-Modal Attachments UI
- **Animated Preview Strip**: Horizontal scrollable list showing active files immediately above the bottom input bar.
- **Obsidian File Badges**: Custom color-coded document indicators for images (`.jpg`), documents (`.pdf`), and spreadsheets (`.xlsx`).
- **OCR Vision Log Pipeline**: Sending messages with attachments automatically cycles mock processing thought logs, inserts an ordered `file_ocr_card`, then clears sent mock attachments so later messages do not repeat OCR accidentally.

### 3. Server-Driven UI (SDUI) Dashboard Widgets
- **Interactive Route Map (`map_itinerary`)**: Renders quadratic flight routes and duration badges using a custom Compose canvas.
- **Gmail List Card (`gmail_list`)**: Beautiful list cards with avatars, subject headers, and dynamic action buttons.
- **Expense Progress Chart (`expense_chart`)**: Displays budget categories, percentages, color legends, and action triggers.

### 4. Dynamic Agent Hub & Room Persistence
- **Adaptive Agent Picker**: Compact chip and expanded profile-card Compose selectors let surfaces choose Hermes, OpenClaw, or Aether with task-aware tags while keeping selection state caller-owned.
- **Integrated Chat Route**: `ChatIntegrationRoute` bridges `ChatUiState` into the Compose shell, preserving ordered bubbles/cards, local mock attachments, thought modes, SDUI actions, offline/error/no-agent states, and streaming lifecycle.
- **Multi-Agent Selector**: Switch between custom registered agents (Hermes, OpenClaw, Aether) with independent timeline databases and transient card/thought state cleared on switch.
- **Offline Room Caching**: Real-time write-through local cache ensuring all timeline elements persist and load instantly offline.

---

## 🛠️ Effortless Testing Guide

To make testing the system as easy as possible, we have provided two main avenues: the **Interactive Web Console** (zero commands needed, fully visual) and a **Terminal Test Script** (`test.sh`).

### A. The Web Console (Recommended & Easiest)
We built a beautiful, fully featured web console directly into the backend orchestrator so you can test all MVI pipelines, attachments, cognitive streams, and widgets in a browser.

1. **Launch/Check the Server**: 
   The Node.js server is already running in the background at `http://localhost:3000/`.
   If you ever need to start it manually, simply run:
   ```bash
   cd gateway-orchestrator && npm start
   ```
2. **Open the Web Console**:
   Open your browser to: **[http://localhost:3000/](http://localhost:3000/)**
3. **Test OCR & Attachments**:
   - Click the **`+`** button next to the input field. It will cycle and attach mock files (`receipt_snapshot.jpg`, `itinerary_lax.pdf`, `expense_breakdown.xlsx`) with premium badges.
   - Click **Send** to watch the Vision Engine trigger and output live multi-modal OCR ingestion logs in the Cognitive Pipeline!
4. **Test SDUI Dashboard Widgets**:
   Type the following keywords in the message input and click send to trigger their respective interactive widgets:
   - **`itinerary`** or **`schedule`** ➡️ Triggers the Canvas Route Map widget.
   - **`email`** or **`receipt`** ➡️ Triggers the Gmail List Card widget.
   - **`budget`** or **`expense`** ➡️ Triggers the Custom Expense Progress Chart.
5. **Test Google Workspace / Calendar Actions**:
   - Type **`help me find a flight`** and click send.
   - Since the Sandbox is active, it will automatically query mock events, check conflicts, and render a booking card.
   - Click **Book Flight** or **Choose Delta** inside the card to test dynamic receipt generation and write-back simulation!

---

### B. Single-Step Shell Script (`./test.sh`)
Use the script for fast, honest local verification. It does **not** auto-start long-running services or hide missing Android build scaffold as success.

1. Start the gateway in another terminal when needed:
   ```bash
   cd gateway-orchestrator && npm start
   ```
2. Run verification from the repo root:
   ```bash
   ./test.sh
   ```
3. Open the browser console after checks when desired:
   ```bash
   ./test.sh --open
   ```

*This script reports PASS/WARN/FAIL for gateway health, a bounded SSE sample, and Android Gradle wrapper availability. Wrapper files are now checked into `android-client-shell/`; actual `assembleDebug` still requires local JDK 17+ and Android tooling.*

---

### C. Android Emulator Visual Smoke (when tooling exists)
Use this path after Android SDK platform-tools/emulator are installed and an emulator/device is available. Do not claim visual smoke pass unless commands run on a real emulator/device.

For persistent shell access on Homebrew installs, add: `export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools; export ANDROID_SDK_ROOT="$ANDROID_HOME"; export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"`. `./test.sh` applies same repo-local bootstrap automatically.

1. Verify local tools and APK:
   ```bash
   java -version
   adb version
   avdmanager list avd
   emulator -list-avds
   cd android-client-shell && ./gradlew assembleDebug
   ls -la build/outputs/apk/debug/HermesAndroidClient-debug.apk
   ```
2. Start TP-026 emulator or attach a device, then install/launch app:
   ```bash
   set -e
   export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
   export ANDROID_SDK_ROOT="$ANDROID_HOME"
   export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"

   # One-time setup if missing; non-destructive, deterministic AVD name.
   sdkmanager --list_installed | grep -q '^  emulator ' || yes | sdkmanager "emulator"
   sdkmanager --list_installed | grep -q '^  system-images;android-35;google_apis;arm64-v8a ' || yes | sdkmanager "system-images;android-35;google_apis;arm64-v8a"
   avdmanager list avd | grep -q "Name: Hermes_TP026_API_35" || \
     echo no | avdmanager create avd -n Hermes_TP026_API_35 -k "system-images;android-35;google_apis;arm64-v8a" --device "pixel_6"

   # Boot, wait until `adb shell getprop sys.boot_completed` returns 1, then install/launch.
   emulator -avd Hermes_TP026_API_35 -no-window -no-snapshot-save -no-boot-anim -gpu swiftshader_indirect &
   EMU_PID=$!
   SERIAL=""
   for i in $(seq 1 60); do
     SERIAL=$(adb devices | awk 'NR>1 && $1 ~ /^emulator-/ && $2=="device" {print $1; exit}')
     if [ -n "$SERIAL" ] && [ "$(adb -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
       break
     fi
     sleep 3
   done
   test -n "$SERIAL" && test "$(adb -s "$SERIAL" shell getprop sys.boot_completed | tr -d '\r')" = "1" || {
     echo "emulator failed to boot within 180s"
     adb -s "$SERIAL" emu kill 2>/dev/null || kill "$EMU_PID" 2>/dev/null || true
     exit 1
   }
   adb -s "$SERIAL" install -r android-client-shell/build/outputs/apk/debug/HermesAndroidClient-debug.apk
   adb -s "$SERIAL" shell am start -n com.universal.messenger/.MainActivity
   adb -s "$SERIAL" emu kill || kill "$EMU_PID"
   ```
   Direct APK install fallback on already-connected target:
   ```bash
   adb install -r android-client-shell/build/outputs/apk/debug/HermesAndroidClient-debug.apk
   adb shell am start -n com.universal.messenger/.MainActivity
   ```
3. Visual checklist:
   - **Launcher/chat shell:** app opens to midnight Hermes chat, header remains readable, timeline/input anchored, no crash.
   - **Agent picker:** switch Hermes/OpenClaw/Aether; selected chip/profile updates and transient cards/thoughts clear on switch.
   - **Streaming mock:** send normal prompt; assistant response appears incrementally with cursor/progress feel, no blocking wait.
   - **Thought pipeline:** thinking logs appear/collapse without layout jumps.
   - **Input:** typing, send, empty/disabled behavior, command chips, and keyboard-safe spacing work.
   - **Files/OCR:** add mock attachments, send, verify preview badges, OCR thought logs, `file_ocr_card`, then attachment strip clears.
   - **Google cards/SDUI:** prompts `itinerary`, `email`, `budget`, and `help me find a flight` render map, Gmail list, expense chart, and booking card actions.
   - **State surfaces:** offline/error/no-agent placeholders remain legible if triggered by local toggles or network loss.

Current Android runtime QA status (updated TP-027): `./test.sh` passes with zero failures (Gateway HTTP 200, SSE budget sample received 3 frames, Android wrapper found) and one honest warning when no emulator/device is already attached. `cd android-client-shell && ./gradlew assembleDebug` passes with `BUILD SUCCESSFUL in 738ms` and emits `HermesAndroidClient-debug.apk`. Prior TP-026 headless smoke evidence remains valid: Android Emulator `36.5.11`, Android 35 Google APIs ARM64 image, AVD `Hermes_TP026_API_35`, `adb install -r android-client-shell/build/outputs/apk/debug/HermesAndroidClient-debug.apk` returned `Success`, and `adb shell am start -n com.universal.messenger/.MainActivity` returned `Starting: Intent { cmp=com.universal.messenger/.MainActivity }` with exit 0. `adb shell monkey -p com.universal.messenger 1` returned 251 despite OK log output, so prefer explicit `am start` for smoke automation. Remaining blocker: human-visible emulator/device QA has not been performed, so do not claim visual checklist pass yet. Recommended next task: run visible emulator/device smoke against checklist above and capture screenshots/logcat if visual sign-off is required.
