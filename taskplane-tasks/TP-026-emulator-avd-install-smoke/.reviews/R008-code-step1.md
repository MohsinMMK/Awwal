# Code Review R008 — Step 1

Verdict: REVISE

## Findings

1. `agents.md:171-173` — install/start failures not fail-closed. Script block has no `set -e` and does not chain `adb install` / `adb shell am start`; final `adb emu kill` can return success, masking failed install or launch. Task success evidence requires install `Success` and `am start` exit 0. Fix: add `set -e` for block or explicit `|| { cleanup; exit 1; }` around install/start.

2. `agents.md:150-153` — “if missing” setup always runs `sdkmanager`. Re-running smoke can hit network/license/download path even when packages already installed, contrary to guarded/repeatable one-time setup. Fix: guard with `sdkmanager --list_installed` checks before install, or document as one-time prerequisite separate from normal smoke.

## Notes

- Prior R007 issues fixed: emulator serial selection now filters `^emulator-`; blocker section clean.
- Headless smoke evidence documented in `STATUS.md` and `CONTEXT.md`; no visual pass claimed.
