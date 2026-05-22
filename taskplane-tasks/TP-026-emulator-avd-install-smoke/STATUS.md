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
- [ ] Step 1 command plan documented with safety guards, package choices, timeouts, and evidence criteria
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
