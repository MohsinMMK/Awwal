# Task: TP-021 - Gradle Wrapper Bootstrap

**Created:** 2026-05-22
**Size:** S

## Review Level: 2 (Plan and Code)

**Assessment:** Adds build tooling wrapper files so Android build can run reproducibly. No app logic/auth/data, but build bootstrap must be safe and verifiable.
**Score:** 4/8 — Blast radius: 1, Pattern novelty: 1, Security: 1, Reversibility: 1

## Mission

Restore or generate a valid Gradle wrapper for `android-client-shell/` so `cd android-client-shell && ./gradlew assembleDebug` can run without system Gradle. Current post-integration health shows settings scaffold exists but `android-client-shell/gradlew` is missing.

## Dependencies

- **None**

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — current testing/build guide

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** Network optional if wrapper distribution must be fetched

## File Scope

- `android-client-shell/gradlew`
- `android-client-shell/gradlew.bat`
- `android-client-shell/gradle/wrapper/gradle-wrapper.properties`
- `android-client-shell/gradle/wrapper/gradle-wrapper.jar`
- `android-client-shell/build.gradle.kts`
- `android-client-shell/settings.gradle.kts`
- `test.sh`
- `agents.md`
- `taskplane-tasks/CONTEXT.md`

## Steps

### Step 0: Preflight

- [ ] Confirm no wrapper files exist and settings/version catalog are present
- [ ] Identify compatible Gradle version for Android Gradle Plugin used by build
- [ ] Prefer standard Gradle wrapper generation if `gradle` is installed; otherwise use safe documented bootstrap path

### Step 1: Add wrapper bootstrap

- [ ] Add valid Gradle wrapper scripts/properties/jar or document exact external blocker
- [ ] Ensure `gradlew` is executable on Unix
- [ ] Keep distribution URL pinned to compatible official Gradle release
- [ ] Do not alter app code except build config if strictly needed for wrapper compatibility

**Artifacts:**
- `android-client-shell/gradlew` (new)
- `android-client-shell/gradlew.bat` (new)
- `android-client-shell/gradle/wrapper/gradle-wrapper.properties` (new)
- `android-client-shell/gradle/wrapper/gradle-wrapper.jar` (new)

### Step 2: Build verification

- [ ] Run `cd android-client-shell && ./gradlew --version`
- [ ] Run `cd android-client-shell && ./gradlew assembleDebug`
- [ ] Run FULL test suite: `./test.sh`
- [ ] Fix all caused failures or document exact external blocker

### Step 3: Documentation & Delivery

- [ ] Update `agents.md` if Android build instructions change
- [ ] Update `taskplane-tasks/CONTEXT.md` with wrapper/build status
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — wrapper/build status

**Check If Affected:**
- `agents.md`
- `test.sh`

## Completion Criteria

- [ ] `android-client-shell/gradlew` exists and is executable
- [ ] `./gradlew --version` runs, or exact blocker documented
- [ ] `assembleDebug` attempted and passes or exact compile/toolchain blocker documented
- [ ] `./test.sh` remains honest

## Git Commit Convention

Use TP-021 prefix in all commits.

## Do NOT

- Download wrapper artifacts from unofficial sources
- Hide build failures as success
- Introduce real OAuth/OCR/backend scope
- Skip verification

---

## Amendments (Added During Execution)
