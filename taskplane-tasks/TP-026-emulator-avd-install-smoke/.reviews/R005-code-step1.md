# Code Review: Step 1 Emulator/device install smoke

Verdict: REVISE

Findings:

1. `agents.md:150-152` says setup is "if missing" but unconditionally runs `avdmanager create avd -n Hermes_TP026_API_35`. After TP-026, that AVD already exists; copy-paste rerun fails or stops under `set -e`, violating reuse-only plan and completion criterion for copy-pasteable smoke commands. Guard with `avdmanager list avd | grep -q "Name: Hermes_TP026_API_35" || echo no | avdmanager create ...`.

2. `STATUS.md:52-55` Step 1 command plan still lists monkey launch as success evidence and says run install/monkey commands, but recorded execution found `adb shell monkey -p com.universal.messenger 1` returns 251 and docs now prefer `am start`. Plan/status now contradicts evidence and can send next runner down known failing path. Update plan text to `adb shell am start -n com.universal.messenger/.MainActivity` and note monkey only as discarded attempt.

Notes:
- R004 boot-complete wait issue fixed with bounded `sys.boot_completed=1` loop.
- Headless pass text correctly avoids claiming human visual smoke.
