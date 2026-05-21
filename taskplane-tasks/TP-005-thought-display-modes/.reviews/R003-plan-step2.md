# Review: Step 2 Plan — Testing & Verification

Verdict: **Needs revision before execution**

Reason: STATUS lists required checks, but not concrete verification plan for UI-only mode behavior. `./test.sh` exercises gateway/web console, not Android Compose thought modes. `assembleDebug` catches compile only. Completion criteria still need targeted validation.

## Must add to Step 2 plan

1. **Exact commands + capture outcome**
   - Run from repo root: `./test.sh`.
   - Run Android build: `cd android-client-shell && ./gradlew assembleDebug`.
   - If either blocked, record command, error, environment reason, and whether failure pre-existing or caused by TP-005.

2. **Targeted source verification**
   - Confirm `ThoughtDisplayMode` has exactly four modes: Hidden, Collapsed Logs, Live Pipeline, Full Timeline.
   - Confirm selector is caller-owned and wired through production chat state, not preview-only.
   - Confirm no Room schema/version change was introduced for selected mode.

3. **Mode behavior verification**
   - Hidden: no pipeline/log section rendered.
   - Collapsed Logs: compact latest activity/count only; no full details unless expanded.
   - Live Pipeline: current/latest pipeline card works.
   - Full Timeline: all mock logs shown chronologically.

4. **Safety wording check**
   - Search UI strings for banned wording: `chain-of-thought`, `reasoning`, `inner thought`.
   - Internal DTO/entity field `thought` may remain, but displayed labels should use Activity/Pipeline/Logs/Details.

5. **Failure handling**
   - Fix TP-005-caused failures before Step 3.
   - Document unrelated/pre-existing blockers in STATUS with enough detail to reproduce.

## Suggested STATUS update

Add checklist items for targeted mode behavior and safe-label verification. Current checklist only proves general test/build status, not task-specific acceptance.

## Review result

Revise Step 2 plan with targeted Android/UI checks, then run verification.
