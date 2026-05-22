# Code Review: Step 1 Emulator/device install smoke

Verdict: REVISE

Findings:

1. `agents.md:154-158` documents wait requirement but command sequence never waits for boot. It starts emulator, runs `adb devices -l`, then immediately installs/launches. Fresh AVD often reaches `device` before `sys.boot_completed=1`; package manager may not be ready, causing flaky `adb install`/`am start`. Add bounded wait loop polling `adb shell getprop sys.boot_completed` equals `1` before install.

Notes:
- Evidence text correctly avoids claiming human visual smoke.
- `am start` replacement for failing monkey path looks reasonable.
