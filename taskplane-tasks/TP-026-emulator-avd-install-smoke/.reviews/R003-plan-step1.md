# Plan Review: Step 1 Emulator/device install smoke

Verdict: Approved.

Findings:

1. Prior blockers addressed. Plan now has ordered command path, deterministic AVD name, non-destructive reuse/create guard, bounded boot wait, PID/emulator cleanup, and named evidence targets.

2. Evidence criteria sufficient. Install `Success`, monkey exit 0, optional crash grep, and exact blocker command/output snippets meet task completion rule: pass or documented external blocker.

3. Safety posture acceptable. Plan avoids deleting AVDs/global SDK content, keeps `./test.sh` default non-blocking, and scopes docs updates to required files.

Minor execution caution:
- If more than one `device` appears, select one serial with `adb -s <serial> ...`; plain `adb install`/`adb shell` can fail with `more than one device/emulator`.
- Keep SDK install manually/time bounded in practice; do not let `sdkmanager` hang indefinitely.

Proceed with Step 1 execution.
