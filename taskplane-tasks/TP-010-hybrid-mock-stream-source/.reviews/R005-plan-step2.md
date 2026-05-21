# Plan Review: TP-010 Step 2 — Testing & Verification

Verdict: REQUEST CHANGES

Findings:
1. Step 2 has checklist, not executable plan. It says plan must cover gateway smoke, node syntax, Android build attempt/blocker, and targeted stream-source verification, but no concrete commands, expected outcomes, or blocker handling recorded.
2. Prior R004 required targeted Android/Kotlin verification for `MockStreamSource.framesFor(...)` keyword widgets and `GATEWAY_WITH_FALLBACK` / `GATEWAY_STRICT` behavior. Current plan still does not say how those paths will be verified.
3. Android build blocker known from prior review (`android-client-shell/gradlew` absent). Plan must explicitly attempt required command and document blocker/alternate validation, not leave generic “build passes or blocker documented”.
4. Gateway checks still under-specified. Since `gateway-orchestrator/server.js` is in scope, plan should include `node --check gateway-orchestrator/server.js` plus `./test.sh` smoke, with failure-fix loop.

Required plan update:
- Add exact command list:
  - `node --check gateway-orchestrator/server.js`
  - `./test.sh`
  - `cd android-client-shell && ./gradlew assembleDebug` attempt, with missing-wrapper blocker if applicable
  - targeted Kotlin/manual verification for local mock frame sequences and gateway unavailable fallback/strict mode
- Define pass criteria for widget frame types: `map_itinerary`, `gmail_list`, `expense_chart`, and generic thought/text frames.
- Define where blockers and failures get recorded in `STATUS.md`.

No approval until Step 2 plan becomes executable and covers prior R004 gaps.
