# R011 Plan Review — Step 2: Testing & Verification

Verdict: APPROVE

Plan matches TP-026 Step 2 requirements:
- Runs `./test.sh`.
- Runs `cd android-client-shell && ./gradlew assembleDebug`.
- Requires install/launch smoke result or exact blocker.
- Requires fixing caused failures.

Good:
- Step 1 already has concrete, bounded smoke command plan: PATH bootstrap, guarded SDK installs, deterministic AVD reuse/create, emulator serial filter, boot-complete fail-closed loop, install, `am start`, cleanup.
- Existing evidence says headless install/launch passed: emulator booted, APK install `Success`, `am start` exit 0.
- Plan preserves key constraint: no visual pass claim without human-visible session.

Execute Step 2 with discipline:
- Record command + exit status + short output for `./test.sh` and `assembleDebug` in `STATUS.md` Discoveries/Execution Log.
- If rerunning smoke, use Step 1 serial-safe `emulator-*` flow or direct connected-device fallback, not `monkey`.
- If smoke not rerun because Step 1 evidence is accepted, explicitly say Step 2 verification reused Step 1 smoke evidence and include exact evidence lines.
- Keep `./test.sh` non-blocking for emulator smoke.

No blocking plan changes.
