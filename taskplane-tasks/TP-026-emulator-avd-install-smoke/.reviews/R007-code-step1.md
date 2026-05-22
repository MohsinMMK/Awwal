# Code Review: Step 1 Emulator/device install smoke

Verdict: REVISE

Findings:

1. `agents.md:159-172` waits on first `adb devices` row with state `device`, not TP-026 emulator serial. If phone/old emulator already attached, loop exits immediately, installs/launches on wrong target, then `adb emu kill` may fail or kill new emulator before smoke runs. This violates deterministic AVD smoke and R003 multiple-device caution. Fix by selecting emulator serial from command output, e.g. wait for `emulator-*`, or capture new emulator serial after launch and use `adb -s "$SERIAL"` only for that target. Keep direct attached-device fallback separate.

2. `STATUS.md:99-106` has review-history table rows under `## Blockers` after `*None*`, with no table header. This corrupts blocker section and can be read as blockers despite none. Move rows into Execution Log/Reviews or remove from Blockers.

Notes:
- R004/R005/R006 issues appear fixed: boot wait gates install, AVD creation is guarded, and `am start` replaced monkey success path.
