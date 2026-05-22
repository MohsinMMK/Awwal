# TP-026: Emulator AVD Install Smoke — Status

**Current Step:** Step 3: Documentation & Delivery
**Status:** ✅ Complete
**Last Updated:** 2026-05-22
**Review Level:** 2
**Review Counter:** 12
**Iteration:** 1
**Size:** M

---

### Step 0: Preflight
**Status:** ✅ Complete
- [x] SDK/emulator tools confirmed
- [x] APK path and package/activity confirmed
- [x] Connected devices checked

---

### Step 1: Emulator/device install smoke
**Status:** ✅ Complete
- [x] Step 1 command plan documented with safety guards, package choices, timeouts, and evidence criteria
- [x] Install/launch attempted on existing target if available
- [x] Emulator package/system image installed if feasible
- [x] AVD created/reused if feasible
- [x] Result/blocker captured
- [x] R004: Add bounded `sys.boot_completed=1` wait loop to `agents.md` smoke commands before install/launch
- [x] R005: Guard `avdmanager create avd` in `agents.md` so existing `Hermes_TP026_API_35` is reused
- [x] R005: Update Step 1 command plan to use `adb shell am start -n com.universal.messenger/.MainActivity` instead of monkey success evidence
- [x] R006: Make `agents.md` boot-complete check fail closed before install/launch
- [x] R007: Make `agents.md` TP-026 emulator command select only `emulator-*` serials, keeping attached-device fallback separate
- [x] R007: Remove stray review rows from `## Blockers` and keep blocker section clean
- [x] R008: Make `agents.md` install/start fail closed before emulator cleanup can mask errors
- [x] R008: Guard `sdkmanager` install in `agents.md` so normal reruns do not hit network when packages exist

---

### Step 2: Testing & Verification
**Status:** ✅ Complete
- [x] `./test.sh` passes
- [x] `assembleDebug` passes
- [x] Smoke pass/blocker recorded
- [x] Failures fixed

---

### Step 3: Documentation & Delivery
**Status:** ✅ Complete
- [x] `agents.md` updated
- [x] Context updated
- [x] Discoveries logged

---

## Step 1 Command Plan

1. Bootstrap SDK PATH: `export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools; export ANDROID_SDK_ROOT="$ANDROID_HOME"; export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"`.
2. Re-check existing targets: `adb devices -l`; if any row state is `device`, run `adb install -r android-client-shell/build/outputs/apk/debug/HermesAndroidClient-debug.apk` and `adb shell am start -n com.universal.messenger/.MainActivity`; success evidence is install `Success`, `am start` exit 0 with `Starting: Intent { cmp=com.universal.messenger/.MainActivity }`, optional `adb logcat -d -t 200 | grep -i "com.universal.messenger\|FATAL EXCEPTION"` no app crash. `adb shell monkey -p com.universal.messenger 1` was tried and discarded because it returned rc 251 despite OK log output.
3. If no target and `emulator` missing, timebox package discovery/install: `sdkmanager --list_installed | grep -E "emulator|system-images;android-35;google_apis;arm64-v8a"`; install with `yes | sdkmanager "emulator" "system-images;android-35;google_apis;arm64-v8a"` only if license/download proceeds non-interactively; acceptable blocker is exact license/download/package error.
4. Use deterministic AVD `Hermes_TP026_API_35`; inspect existing via `avdmanager list avd | grep -A8 "Name: Hermes_TP026_API_35"`; reuse only that AVD; never delete or overwrite user AVDs; create only when absent: `echo no | avdmanager create avd -n Hermes_TP026_API_35 -k "system-images;android-35;google_apis;arm64-v8a" --device "pixel_6"`.
5. Boot timeboxed emulator with PID tracking: `emulator -avd Hermes_TP026_API_35 -no-snapshot-save -no-boot-anim & EMU_PID=$!`; bound wait with a 180s loop over `adb devices | grep -q "device$"` and `adb shell getprop sys.boot_completed` rather than raw `adb wait-for-device`; if booted, run install and `adb shell am start -n com.universal.messenger/.MainActivity` evidence commands.
6. Cleanup after smoke/blocker capture without deleting AVD/global SDK content: prefer `adb emu kill`; if emulator command is still running, `kill "$EMU_PID"` as fallback.
7. Record blocker/pass evidence in exact targets: `STATUS.md` Discoveries/Blockers, `taskplane-tasks/CONTEXT.md`, and `agents.md`; include command, exit status when available, and short output snippet for SDK install, AVD create/reuse, emulator boot, APK install, and launch.
8. Keep `./test.sh` default non-blocking; add helper text only if it improves repeatability.

## Reviews
| # | Type | Step | Verdict | File |
|---|------|------|---------|------|
| R001 | Plan | 1 | REVISE | `.reviews/R001-plan-step1.md` |
| R002 | Plan | 1 | REVISE | `.reviews/R002-plan-step1.md` |
| R003 | Plan | 1 | APPROVE | `.reviews/R003-plan-step1.md` |
| R004 | Code | 1 | REVISE | `.reviews/R004-code-step1.md` |
| R005 | Code | 1 | REVISE | `.reviews/R005-code-step1.md` |
| R006 | Code | 1 | REVISE | `.reviews/R006-code-step1.md` |
| R007 | Code | 1 | REVISE | `.reviews/R007-code-step1.md` |
| R008 | Code | 1 | REVISE | `.reviews/R008-code-step1.md` |
| R009 | Code | 1 | REVISE | `.reviews/R009-code-step1.md` |
| R010 | Code | 1 | UNAVAILABLE | reviewer exited 143/no output |
| R011 | Plan | 2 | APPROVE | `.reviews/R011-plan-step2.md` |
| R012 | Code | 2 | APPROVE | `.reviews/R012-code-step2.md` |

## Discoveries
| Discovery | Disposition | Location |
|-----------|-------------|----------|
| TP-025 PATH bootstrap exposes `adb`, `sdkmanager`, and `avdmanager` under `/opt/homebrew/share/android-commandlinetools`; `emulator` binary is not on PATH (`/bin/bash: emulator: command not found`). | Treat emulator package install as Step 1 work; device smoke can still use adb if target exists. | Step 0 preflight |
| Debug APK exists at `android-client-shell/build/outputs/apk/debug/HermesAndroidClient-debug.apk`; package `com.universal.messenger`; launcher activity `.MainActivity`. | Use for install/launch smoke commands. | Step 0 preflight |
| `adb devices -l` returned only header: `List of devices attached`; no connected device/emulator. | Step 1 must try SDK/emulator setup or document external blocker. | Step 0 preflight |
| Existing target check repeated before install; `adb devices -l` still returned only header, so no install/launch attempt could target hardware/emulator. | Proceeded to SDK/emulator package feasibility. | Step 1 smoke |
| Installed Android Emulator `36.5.11` and `system-images;android-35;google_apis;arm64-v8a` via `yes \| sdkmanager`; first combined command hit 300s after installing emulator, second system-image-only command completed within 600s. | Emulator/AVD creation feasible on this machine. | Step 1 smoke |
| Created deterministic AVD `Hermes_TP026_API_35` with `pixel_6`, target Android 15 Google APIs `google_apis/arm64-v8a`, path `/Users/mohsinkhan/.android/avd/Hermes_TP026_API_35.avd`. | Use this AVD for TP-026 install/launch smoke; do not delete user AVDs. | Step 1 smoke |
| Headless emulator booted on `emulator-5554` (`sys.boot_completed=1` at poll 8); `adb install -r android-client-shell/build/outputs/apk/debug/HermesAndroidClient-debug.apk` returned `Success`; `adb shell am start -n com.universal.messenger/.MainActivity` returned `Starting: Intent { cmp=com.universal.messenger/.MainActivity }` and exit 0; emulator killed with `adb emu kill`. | Install/launch smoke passed headlessly; visual checklist not claimed. | Step 1 smoke |
| `./test.sh` passed with warnings: gateway HTTP 200, SSE 3 frames, Android wrapper found; warning was no emulator/device attached during default non-blocking check. | Accepted; default test intentionally avoids booting emulator. | Step 2 verification |
| `cd android-client-shell && ./gradlew assembleDebug` returned `BUILD SUCCESSFUL in 8s`; APK tasks up-to-date. | Build verification passed. | Step 2 verification |
| Verification smoke booted `Hermes_TP026_API_35` headlessly, selected `emulator-5554`, reached `sys.boot_completed=1` at poll 8, `adb install -r ...HermesAndroidClient-debug.apk` returned `Success`, and `adb shell am start -n com.universal.messenger/.MainActivity` returned `Starting: Intent { cmp=com.universal.messenger/.MainActivity }`; emulator killed cleanly. | Install/launch smoke verified again; visual pass still not claimed. | Step 2 verification |
| No caused failures remained after rerun: `./test.sh` had zero FAIL, Gradle build succeeded, install/launch smoke succeeded. | Nothing further to fix for Step 2. | Step 2 verification |
| `adb shell monkey -p com.universal.messenger 1` returned rc 251 despite OK log output. | Prefer explicit `adb shell am start -n com.universal.messenger/.MainActivity` for repeatable automation. | Step 1 smoke |

## Execution Log
| Timestamp | Action | Outcome |
|-----------|--------|---------|
| 2026-05-22 | Task staged | PROMPT.md and STATUS.md created |
| 2026-05-22 09:04 | Task started | Runtime V2 lane-runner execution |
| 2026-05-22 09:04 | Step 0 started | Preflight |
| 2026-05-22 14:35 | Step 0 completed | adb/sdkmanager/avdmanager found; emulator missing; no devices attached |
| 2026-05-22 14:36 | Step 1 plan review | R001 REVISE: add concrete command path, bounded installs, AVD safety guard, launch evidence |
| 2026-05-22 14:39 | Step 1 plan review | R002 REVISE: bound wait-for-device, add emulator cleanup, name evidence targets |
| 2026-05-22 14:40 | Step 1 plan review | R003 APPROVE; execute with serial selection if multiple devices |
| 2026-05-22 14:58 | Step 1 code review | R004 REVISE: agents.md command sequence needs bounded boot-complete wait before install |
| 2026-05-22 15:01 | Step 1 code review | R005 REVISE: guard AVD create and remove monkey success evidence from plan |
| 2026-05-22 15:04 | Step 1 code review | R006 REVISE: boot-complete check must stop install/launch on timeout |
| 2026-05-22 15:06 | Step 1 code review | R007 REVISE: TP-026 emulator serial selection must avoid attached devices; Blockers section had stray review rows |
| 2026-05-22 15:09 | Step 1 code review | R008 REVISE: install/start must fail closed; sdkmanager setup must be guarded for reruns |
| 2026-05-22 15:12 | Step 1 code review | R009 REVISE: remove review rows auto-appended under Blockers |
| 2026-05-22 15:13 | Step 1 code review | R010 UNAVAILABLE after R009 fixes; proceeding with caution per review protocol |
| 2026-05-22 15:14 | Step 2 plan review | R011 APPROVE |
| 2026-05-22 15:20 | Step 2 code review | R012 APPROVE |
| 2026-05-22 15:22 | Step 3 completed | Documentation and delivery notes verified; task complete |
| 2026-05-22 09:47 | Worker iter 1 | done in 2603s, tools: 142 |
| 2026-05-22 09:47 | Task complete | .DONE created |

## Blockers
*None*
