# Task: TP-025 - Android SDK Path Bootstrap

**Created:** 2026-05-22
**Size:** S

## Review Level: 1 (Plan Only)

**Assessment:** Dev-environment/test helper cleanup. Touches scripts/docs only, no app runtime logic.
**Score:** 2/8 — Blast radius: 1, Pattern novelty: 0, Security: 0, Reversibility: 1

## Mission

Make Android SDK tools discoverable from repo commands without relying on interactive shell state. `adb` exists at `/opt/homebrew/share/android-commandlinetools/platform-tools/adb` but is not on PATH. Update project scripts/docs so `./test.sh`, emulator smoke helpers, and future agents can locate `adb`, `sdkmanager`, and emulator tools deterministically.

## Dependencies

- **None**

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — current Android smoke/test instructions

## Environment

- **Workspace:** repo root
- **Services required:** Android SDK command-line tools installed at `/opt/homebrew/share/android-commandlinetools`

## File Scope

- `test.sh`
- `agents.md`
- `taskplane-tasks/CONTEXT.md`

## Steps

### Step 0: Preflight

- [ ] Confirm `adb`, `sdkmanager`, and `avdmanager` actual locations
- [ ] Confirm current `./test.sh --emulator-smoke` behavior

### Step 1: Deterministic SDK path bootstrap

- [ ] Add path discovery/helper logic to `test.sh` for Homebrew Android command-line tools
- [ ] Ensure `adb devices` can be invoked by script even if shell PATH lacks platform-tools
- [ ] Update docs with one-line PATH export for user shells
- [ ] Keep normal `./test.sh` non-flaky and non-blocking when no device exists

**Artifacts:**
- `test.sh` (modified)
- `agents.md` (modified)
- `taskplane-tasks/CONTEXT.md` (modified)

### Step 2: Testing & Verification

- [ ] Run `./test.sh`
- [ ] Run `./test.sh --emulator-smoke` or documented smoke helper mode
- [ ] Run `cd android-client-shell && ./gradlew assembleDebug`
- [ ] Fix all caused failures

### Step 3: Documentation & Delivery

- [ ] Update `taskplane-tasks/CONTEXT.md` with SDK path status
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `agents.md` — SDK PATH/bootstrap instructions
- `taskplane-tasks/CONTEXT.md` — current SDK tool status

**Check If Affected:**
- `test.sh`

## Completion Criteria

- [ ] Script can find platform-tools `adb`
- [ ] Standard tests/build still pass
- [ ] Docs contain exact PATH export

## Git Commit Convention

Use TP-025 prefix in all commits.

## Do NOT

- Require an emulator for normal `./test.sh`
- Hardcode user-specific paths except documented Homebrew fallback paths
- Skip verification

---

## Amendments (Added During Execution)
