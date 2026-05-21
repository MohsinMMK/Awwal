# Task: TP-016 - Android Gradle Scaffold

**Created:** 2026-05-22
**Size:** M

## Review Level: 2 (Plan and Code)

**Assessment:** Restores Android build scaffold. Touches project build files, no auth/data.
**Score:** 4/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 2

## Mission

Make `android-client-shell/` buildable as a real Gradle Android project. Current health check finds `build.gradle.kts` but no Gradle wrapper/settings scaffold. Add or restore minimal scaffold needed for repeatable `assembleDebug`.

## Dependencies

- **None**

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — project architecture and testing guide

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/settings.gradle.kts`
- `android-client-shell/gradle/wrapper/*`
- `android-client-shell/gradlew`
- `android-client-shell/gradlew.bat`
- `android-client-shell/gradle/libs.versions.toml`
- `android-client-shell/build.gradle.kts`

## Steps

### Step 0: Preflight
- [ ] Inspect current Android Gradle files and plugin aliases
- [ ] Determine minimal scaffold needed for local build

### Step 1: Restore build scaffold
- [ ] Add settings/plugin management/version catalog or adjust build file to match available scaffold
- [ ] Add Gradle wrapper files if feasible using installed tooling; otherwise document exact blocker
- [ ] Keep Android package/module layout unchanged
- [ ] Run targeted Gradle command or explain missing external dependency

### Step 2: Testing & Verification
- [ ] Run FULL test suite: `./test.sh`
- [ ] Run `cd android-client-shell && ./gradlew assembleDebug` if wrapper available
- [ ] Fix failures caused by this task

### Step 3: Documentation & Delivery
- [ ] Update `agents.md` testing guide if build command changes
- [ ] Update `taskplane-tasks/CONTEXT.md` with scaffold status
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md`

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Android build scaffold exists or blocker is explicit and actionable
- [ ] `./test.sh` reflects true build status

## Git Commit Convention

Use TP-016 prefix in all commits.

## Do NOT

- Fake build success
- Change app package identity unnecessarily
- Skip verification

---

## Amendments (Added During Execution)
