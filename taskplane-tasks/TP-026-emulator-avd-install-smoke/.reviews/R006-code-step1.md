# Code Review: Step 1 Emulator/device install smoke

Verdict: REVISE

Findings:

1. `agents.md:166-168` boot-complete check does not gate install/launch in normal shell. `test -n "$SERIAL" && test ...` returns nonzero on boot timeout, but pasted command block continues because no `set -e`/`|| exit` and install/start still run. This can produce noisy `adb -s "" ...` failures or target wrong device, and docs no longer capture clean blocker. Fix: add `set -e` at top of block or wrap boot check with `|| { echo "emulator failed to boot"; adb -s "$SERIAL" emu kill || kill "$EMU_PID"; exit 1; }` before install.

Notes:
- R004 boot polling added.
- R005 AVD create guard and `am start` plan update fixed.
