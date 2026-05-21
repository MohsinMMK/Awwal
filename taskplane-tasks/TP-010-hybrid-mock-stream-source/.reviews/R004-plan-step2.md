# Plan Review: TP-010 Step 2 — Testing & Verification

Verdict: REQUEST CHANGES

Findings:
1. Step 2 plan relies on `./test.sh`, but that script only starts/exercises gateway SSE. It does not verify Android `MockStreamSource`, `StreamProcessor` mode selection, or gateway-unavailable fallback. Add targeted checks for local deterministic frames and fallback/strict gateway behavior, or document why not possible.
2. Android build command in prompt is likely blocked: `android-client-shell/gradlew` absent. Plan should state alternate build path if available, or explicitly document blocker after attempting required command. Do not leave as generic checklist.

Required plan updates:
- Run `./test.sh` for gateway smoke.
- Run `node --check gateway-orchestrator/server.js` before/with full smoke, since gateway changed in scope.
- Attempt Android build exactly from prompt; if wrapper missing, record blocker and any alternate validation used.
- Add targeted Android/Kotlin verification for `MockStreamSource.framesFor(...)` widget keywords and `GATEWAY_WITH_FALLBACK` unavailable gateway path, even if manual/compile-only due project test gaps.

Notes:
- Step 1 code review already found Android compile blocked by missing wrapper. Step 2 plan must handle that known fact, not rediscover silently.
