# R001 Plan Review — Step 1: Fast dev verification loop

Verdict: Changes requested.

No concrete Step 1 implementation plan found in `STATUS.md`; only checklist present. Need plan before implementation, or status must record intended approach.

Required plan fixes:

- Gateway check must not hide failure. Current script auto-starts long-running server and reports success if launch works. Plan should either avoid auto-start or print PID + cleanup command + clear ownership.
- SSE sample must be bounded. Add timeout/max-lines, endpoint status check, and fail/warn output when no frames arrive. Avoid infinite `curl | while read` hang.
- Android build availability must be explicit. Detect `android-client-shell/gradlew`, root `gradlew`, `settings.gradle(.kts)`, and build file. If scaffold missing, warn/action message; do not claim Android build passed.
- Script safety must be specified: non-destructive, no package install, no writes beyond optional temp, no background process leak, portable when `open` unavailable/CI.
- Output semantics needed: pass/warn/fail labels and exit-code policy. Gateway unavailable likely fail for gateway/SSE verification; missing Android scaffold likely warn with actionable message unless task decides hard fail.
- Docs update decision needed. If UX changes from auto-open/auto-start to explicit flags, update `agents.md`.
- Verification plan needed for both scenarios: gateway running, gateway absent, Android scaffold missing.

Suggested Step 1 plan shape:

1. Refactor `test.sh` into checks: gateway health, bounded SSE sample, Android build availability, optional browser open.
2. Remove automatic server start by default, or gate behind explicit flag and print cleanup.
3. Add Android scaffold detection with actionable restore/run instructions.
4. Add clear summary table and exit code rules.
5. Update `agents.md` only if command flags/behavior change.

Do not proceed until plan records these choices.
