# Plan Review: TP-015 Step 2 — Testing & Verification

Verdict: **Revise plan before execution**

## Why

Step 2 plan in `STATUS.md` only repeats checklist. Not enough for verification step with known scaffold/gateway caveats.

Gaps:

1. `./test.sh` not full Android build. It checks gateway/SSE plus Gradle scaffold availability only. Plan must still run `cd android-client-shell && ./gradlew assembleDebug` if wrapper/settings exist, or document blocker explicitly.
2. Gateway dependency unclear. `./test.sh` fails gateway/SSE unless local server running. Plan must say start `gateway-orchestrator` or record gateway unavailable as failure/blocker, not silently skip.
3. Preview/demo verification vague. Plan must name key states/files to inspect or compile: integrated route entrypoint, agent selector states, offline/no-agent/error states, SDUI cards, attachment/OCR thoughts, thought modes, preview galleries.
4. Failure triage missing. Plan must separate integration regressions to fix now from pre-existing scaffold blockers to document. “Fix all failures” alone can hide missing scaffold problems.
5. Evidence logging missing. Step requires clear verification results. Plan must write command outputs/status into `STATUS.md` Execution Log/Discoveries/Blockers.

## Required revisions

Add concrete sequence:

1. Record environment and git state.
2. Start/check gateway: `cd gateway-orchestrator && npm start` in separate shell, or document unavailable gateway.
3. Run `./test.sh` from repo root; capture PASS/WARN/FAIL summary.
4. Run Android build command when possible: `cd android-client-shell && ./gradlew assembleDebug`. If no wrapper/settings, document exact missing files as blocker/warning and do not claim build pass.
5. Verify preview/demo states by named entrypoints/files and expected coverage: `ChatIntegrationRoute` reachable from `ChatScreenPreview`, `ChatPreviewGallery`, `AgentPreviewGallery`, `ThoughtPreviewGallery`, mock attachments/OCR, SDUI cards, offline/no-agent/error states.
6. Fix integration-caused failures and rerun affected checks.
7. Update `STATUS.md` with command results, blockers, and discoveries.

## Approval condition

Approve once plan includes commands, expected artifacts/evidence, explicit blocker handling, and named preview/demo states.
