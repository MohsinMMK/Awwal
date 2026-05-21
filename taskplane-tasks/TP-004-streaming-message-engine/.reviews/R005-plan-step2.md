# Plan Review — TP-004 Step 2: Testing & Verification

Verdict: **REVISE**

## Findings

1. **High — `./test.sh` does not verify Android streaming engine**
   `test.sh` starts/checks gateway, curls backend SSE, opens browser. It does not compile `ChatViewModel`, `StreamingModels`, or Compose `ui/streaming` code touched by Step 1. Plan must add Android-specific verification or explicit blocker evidence.

2. **High — Gradle build command is known blocked but plan lacks blocker handling detail**
   `android-client-shell/` has no `gradlew`; root also lacks wrapper. Step 2 requires `cd android-client-shell && ./gradlew assembleDebug` or documented blocker. Plan must require recording exact failure (`./gradlew: No such file or directory`) and not marking build passed. If system `gradle` exists, attempt `gradle assembleDebug` before blocker note.

3. **Medium — No regression verification for Step 1 fixes**
   R002/R003 fixed cancellation, agent switch cleanup, typed prompt send, SSE default. Plan should include manual/static checks for these paths: send typed prompt creates streaming state, cancel discards/preserves per chosen semantics, agent switch clears stream, SSE default remains while mock source usable.

## Required plan changes

- Run `./test.sh`; capture pass/fail and any server/dependency blocker.
- Attempt Android build exactly as prompt says; if wrapper missing, document blocker with exact command/output. Optionally try installed `gradle assembleDebug` and record result.
- Add targeted verification checklist for streaming engine behavior and prior review regressions.
- Only mark Step 2 complete when failures fixed or blockers documented in `STATUS.md` discoveries/blockers.
