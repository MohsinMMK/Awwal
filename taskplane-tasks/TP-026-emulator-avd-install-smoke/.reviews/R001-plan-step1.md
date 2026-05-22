# Plan Review: Step 1 Emulator/device install smoke

Verdict: Needs changes.

Findings:

1. Missing concrete Step 1 command path. STATUS has checklist only. Need exact ordered commands for: `adb devices -l`, `sdkmanager --list_installed`, package install attempt, AVD create/reuse, emulator boot, `adb install`, `adb shell monkey -p com.universal.messenger 1`.

2. Emulator install feasibility not bounded. Current check shows `adb`, `sdkmanager`, `avdmanager` found, `emulator` missing, no devices, APK exists. Plan must specify non-interactive/timeboxed install, acceptable package names, and exact blocker capture if license/download/system image unavailable.

3. AVD safety guard missing. Must reuse only deterministic TP-026 AVD or create new one; must not delete/overwrite user AVDs/global SDK content. If AVD exists with same name, inspect before reuse.

4. Launch success criteria too vague. Need define evidence: device listed as `device`, APK install success, launch command exit 0, optional `adb logcat -d` crash check for package. Visual smoke cannot be claimed without real emulator/device.

Required plan updates:
- Use deterministic AVD name, e.g. `Hermes_TP026_API_35`.
- Prefer lightweight image if available, e.g. `system-images;android-35;google_apis;arm64-v8a` on Apple Silicon; document exact alternative if unavailable.
- Timebox emulator boot with `adb wait-for-device` plus property check `sys.boot_completed=1`.
- Capture exact command/output in STATUS/CONTEXT/agents when blocked.
- Keep `./test.sh` non-blocking; no mandatory emulator boot in default test.

Proceed after plan names commands, safety checks, timeouts, and evidence format.
