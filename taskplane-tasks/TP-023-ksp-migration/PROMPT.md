# Task: TP-023 - KSP Migration

**Created:** 2026-05-22
**Size:** M

## Review Level: 2 (Plan and Code)

**Assessment:** Build-system migration from kapt to KSP touches Gradle and annotation processing. No app behavior change, but compile pipeline risk.
**Score:** 4/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 2

## Mission

Remove remaining Kotlin 2.0 kapt fallback warning by migrating annotation processing from `kotlin-kapt` to KSP where feasible. Preserve app behavior and keep `assembleDebug` green.

## Dependencies

- **None**

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — build/test guide

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** Android SDK/JDK installed locally

## File Scope

- `android-client-shell/build.gradle.kts`
- `android-client-shell/gradle/libs.versions.toml`
- `android-client-shell/gradle.properties`

## Steps

### Step 0: Preflight

- [ ] Confirm current kapt warning in `assembleDebug`
- [ ] Identify all `kapt(...)` usages and plugins
- [ ] Confirm compatible KSP version for Kotlin version

### Step 1: Migrate annotation processing to KSP

- [ ] Add KSP plugin/version alias
- [ ] Replace `kotlin-kapt` plugin with KSP where feasible
- [ ] Replace `kapt(...)` dependencies with `ksp(...)`
- [ ] Keep Hilt/Room compiler behavior intact

**Artifacts:**
- `android-client-shell/build.gradle.kts` (modified)
- `android-client-shell/gradle/libs.versions.toml` (modified)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Run `cd android-client-shell && ./gradlew assembleDebug`
- [ ] Confirm kapt fallback warning is gone or document why it remains
- [ ] Fix all caused failures

### Step 3: Documentation & Delivery

- [ ] Update `taskplane-tasks/CONTEXT.md` if build pipeline changes
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — if build pipeline changes materially

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] `assembleDebug` passes
- [ ] kapt fallback warning removed or exact reason documented
- [ ] No app behavior change

## Git Commit Convention

Use TP-023 prefix in all commits.

## Do NOT

- Change UI/product behavior
- Add unrelated dependencies
- Skip verification

---

## Amendments (Added During Execution)
