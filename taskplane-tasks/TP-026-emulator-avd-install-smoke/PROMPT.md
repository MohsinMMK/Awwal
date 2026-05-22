# Task: TP-026 - Emulator AVD Install Smoke

**Created:** 2026-05-22
**Size:** M

## Review Level: 2 (Plan and Code)

**Assessment:** Installs/configures emulator tooling or documents exact blockers; may touch test helper/docs only. External SDK operations need careful verification.
**Score:** 4/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 2

## Mission

Complete Android emulator/device smoke as far as this machine allows. Install or discover emulator tooling, create or reuse a small AVD if feasible, build the APK, install it via `adb`, and launch `com.universal.messenger/.MainActivity`. If any external blocker remains, document exact command/output and next manual step.

## Dependencies

- **Task:** TP-025 (SDK path bootstrap must be available)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — Android smoke instructions

## Environment

- **Workspace:** repo root and `android-client-shell/`
- **Services required:** Android SDK/JDK; emulator/device optional but should be attempted safely

## File Scope

- `test.sh`
- `agents.md`
- `taskplane-tasks/CONTEXT.md`

## Steps

### Step 0: Preflight

- [ ] Confirm `adb`, `sdkmanager`, `avdmanager`, and `emulator` availability after TP-025
- [ ] Confirm debug APK build path and package/activity names
- [ ] Check connected devices with `adb devices`

### Step 1: Emulator/device install smoke

- [ ] If device/emulator already available, install debug APK and launch MainActivity
- [ ] If emulator missing but SDK manager available, install emulator package and a compatible system image if feasible
- [ ] Create/reuse an AVD with deterministic name if feasible and non-destructive
- [ ] Capture install/launch result or exact blocker in docs/context

**Artifacts:**
- `agents.md` (modified)
- `test.sh` (modified if helper improves repeatability)
- `taskplane-tasks/CONTEXT.md` (modified)

### Step 2: Testing & Verification

- [ ] Run `./test.sh`
- [ ] Run `cd android-client-shell && ./gradlew assembleDebug`
- [ ] Run install/launch smoke or record exact blocker output
- [ ] Fix all caused failures

### Step 3: Documentation & Delivery

- [ ] Update `agents.md` with final exact smoke command sequence
- [ ] Update `taskplane-tasks/CONTEXT.md` with pass/blocker status
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `agents.md` — install/launch smoke command sequence
- `taskplane-tasks/CONTEXT.md` — actual environment result

**Check If Affected:**
- `test.sh`

## Completion Criteria

- [ ] APK install/launch succeeds, or exact external blocker documented with command output
- [ ] Build/test remain green
- [ ] Future smoke commands are copy-pasteable

## Git Commit Convention

Use TP-026 prefix in all commits.

## Do NOT

- Claim visual/emulator pass without real evidence
- Delete user AVDs or global SDK content
- Add flaky blocking smoke to normal `./test.sh`
- Skip verification

---

## Amendments (Added During Execution)
