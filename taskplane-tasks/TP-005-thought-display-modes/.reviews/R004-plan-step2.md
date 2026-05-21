# Review: Step 2 Plan — Testing & Verification

Verdict: **APPROVE**

Revised Step 2 plan now covers required verification beyond compile/test smoke checks.

## Why approved

- Keeps required full verification commands:
  - `./test.sh`
  - `cd android-client-shell && ./gradlew assembleDebug`
- Adds targeted source verification for:
  - exactly four `ThoughtDisplayMode` modes
  - caller-owned selector state wired through production chat path
  - no Room schema/version change
- Adds mode-behavior checks for:
  - Hidden
  - Collapsed Logs
  - Live Pipeline
  - Full Timeline
- Adds safe-label search for banned UI wording:
  - `chain-of-thought`
  - `reasoning`
  - `inner thought`
- Includes failure handling: fix TP-005-caused failures, document unrelated blockers.

## Execution notes

During Step 2, record command outcomes in STATUS execution log. If build/test blocked, include command, error summary, environment cause, and caused-vs-preexisting assessment.

## Review result

Proceed with Step 2 execution.
