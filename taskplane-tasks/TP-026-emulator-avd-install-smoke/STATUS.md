# TP-026: Emulator AVD Install Smoke — Status

**Current Step:** Step 1: Emulator/device install smoke
**Status:** 🟡 In Progress
**Last Updated:** 2026-05-22
**Review Level:** 2
**Review Counter:** 1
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
**Status:** 🟨 In Progress
- [x] Step 1 command plan documented with safety guards, package choices, timeouts, and evidence criteria
- [ ] Install/launch attempted on existing target if available
- [ ] Emulator package/system image installed if feasible
- [ ] AVD created/reused if feasible
- [ ] Result/blocker captured

---

### Step 2: Testing & Verification
**Status:** ⬜ Not Started
- [ ] `./test.sh` passes
- [ ] `assembleDebug` passes
- [ ] Smoke pass/blocker recorded
- [ ] Failures fixed

---

### Step 3: Documentation & Delivery
**Status:** ⬜ Not Started
- [ ] `agents.md` updated
- [ ] Context updated
- [ ] Discoveries logged

---

## Step 1 Command Plan

1. Bootstrap SDK PATH: `export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools; export ANDROID_SDK_ROOT="$ANDROID_HOME"; export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"`.
2. Re-check existing targets: `adb devices -l`; if any row state is `device`, run `adb install -r android-client-shell/build/outputs/apk/debug/HermesAndroidClient-debug.apk` and `adb shell monkey -p com.universal.messenger 1`; success evidence is install `Success`, monkey exit 0, optional `adb logcat -d -t 200 | grep -i "com.universal.messenger\|FATAL EXCEPTION"` no app crash.
3. If no target and `emulator` missing, timebox package discovery/install: `sdkmanager --list_installed | grep -E "emulator|system-images;android-35;google_apis;arm64-v8a"`; install with `yes | sdkmanager "emulator" "system-images;android-35;google_apis;arm64-v8a"` only if license/download proceeds non-interactively; acceptable blocker is exact license/download/package error.
4. Use deterministic AVD `Hermes_TP026_API_35`; inspect existing via `avdmanager list avd | grep -A8 "Name: Hermes_TP026_API_35"`; reuse only that AVD; never delete or overwrite user AVDs; create only when absent: `echo no | avdmanager create avd -n Hermes_TP026_API_35 -k "system-images;android-35;google_apis;arm64-v8a" --device "pixel_6"`.
5. Boot timeboxed emulator: `emulator -avd Hermes_TP026_API_35 -no-snapshot-save -no-boot-anim` in background, then `adb wait-for-device` and poll `adb shell getprop sys.boot_completed` up to 180s for `1`; if booted, run install/monkey evidence commands. Do not claim visual pass without real device/emulator.
6. Keep `./test.sh` default non-blocking; add helper text only if it improves repeatability.

## Reviews
| # | Type | Step | Verdict | File |
|---|------|------|---------|------|
| R001 | Plan | 1 | REVISE | `.reviews/R001-plan-step1.md` |

## Discoveries
| Discovery | Disposition | Location |
|-----------|-------------|----------|
| TP-025 PATH bootstrap exposes `adb`, `sdkmanager`, and `avdmanager` under `/opt/homebrew/share/android-commandlinetools`; `emulator` binary is not on PATH (`/bin/bash: emulator: command not found`). | Treat emulator package install as Step 1 work; device smoke can still use adb if target exists. | Step 0 preflight |
| Debug APK exists at `android-client-shell/build/outputs/apk/debug/HermesAndroidClient-debug.apk`; package `com.universal.messenger`; launcher activity `.MainActivity`. | Use for install/launch smoke commands. | Step 0 preflight |
| `adb devices -l` returned only header: `List of devices attached`; no connected device/emulator. | Step 1 must try SDK/emulator setup or document external blocker. | Step 0 preflight |

## Execution Log
| Timestamp | Action | Outcome |
|-----------|--------|---------|
| 2026-05-22 | Task staged | PROMPT.md and STATUS.md created |
| 2026-05-22 09:04 | Task started | Runtime V2 lane-runner execution |
| 2026-05-22 09:04 | Step 0 started | Preflight |
| 2026-05-22 14:35 | Step 0 completed | adb/sdkmanager/avdmanager found; emulator missing; no devices attached |
| 2026-05-22 14:36 | Step 1 plan review | R001 REVISE: add concrete command path, bounded installs, AVD safety guard, launch evidence |

## Blockers
*None*
| 2026-05-22 09:06 | Review R001 | plan Step 1: UNKNOWN |
