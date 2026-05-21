# Task: TP-018 - Android Build Fix Pass

**Created:** 2026-05-22
**Size:** M

## Review Level: 2 (Plan and Code)

**Assessment:** Build fix pass may touch multiple Android files. No auth/data, but compile correctness is central.
**Score:** 5/8 — Blast radius: 2, Pattern novelty: 1, Security: 0, Reversibility: 2

## Mission

After scaffold and entrypoint exist, run Android build and fix compile errors from integrated prototype. Goal: honest `assembleDebug` pass or concise blocker with exact failing dependency/tooling.

## Dependencies

- **Task:** TP-016 (Android scaffold available)
- **Task:** TP-017 (App entrypoint route available)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — Android architecture

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/**`
- `android-client-shell/build.gradle.kts`
- `android-client-shell/settings.gradle.kts`
- `android-client-shell/gradle/libs.versions.toml`

## Steps

### Step 0: Preflight
- [ ] Confirm TP-016/TP-017 outputs exist
- [ ] Run initial Android build to capture failures

### Step 1: Fix compile errors
- [ ] Fix imports, API mismatches, type errors, and missing resources caused by prototype integration
- [ ] Keep fixes narrow; do not redesign features
- [ ] Preserve mock-only scope
- [ ] Run targeted build iterations

### Step 2: Testing & Verification
- [ ] Run FULL test suite: `./test.sh`
- [ ] Run `cd android-client-shell && ./gradlew assembleDebug`
- [ ] Fix all caused failures or document external blocker exactly

### Step 3: Documentation & Delivery
- [ ] Update context with build result
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — Android build state

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Android build passes, or blocker is exact and actionable
- [ ] Test script remains honest

## Git Commit Convention

Use TP-018 prefix in all commits.

## Do NOT

- Hide build failures
- Introduce real services
- Skip verification

---

## Amendments (Added During Execution)
