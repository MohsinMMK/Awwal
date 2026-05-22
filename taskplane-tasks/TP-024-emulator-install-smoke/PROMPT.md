# Task: TP-024 - Emulator Install Smoke

**Created:** 2026-05-22
**Size:** S

## Review Level: 1 (Plan Only)

**Assessment:** Runs or documents emulator install smoke after build success. Mostly docs/test script, low code risk.
**Score:** 2/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 0

## Mission

Verify Hermes Android APK can be installed/launched on available emulator/device, or document exact missing emulator setup. Add clear smoke commands for future runs.

## Dependencies

- **Task:** TP-023 (Build pipeline should be clean)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — current testing guide

## Environment

- **Workspace:** repo root and `android-client-shell/`
- **Services required:** Android SDK/JDK; emulator/device optional

## File Scope

- `agents.md`
- `test.sh`
- `taskplane-tasks/CONTEXT.md`

## Steps

### Step 0: Preflight

- [ ] Check `adb`, emulator, and connected device availability
- [ ] Confirm `assembleDebug` APK path exists or build it

### Step 1: Install/launch smoke path

- [ ] If device/emulator available, install debug APK and launch main activity
- [ ] If not available, document exact commands and missing setup
- [ ] Add safe optional helper to `test.sh` only if useful and non-flaky
- [ ] Document expected first-screen smoke checklist

**Artifacts:**
- `agents.md` (modified)
- `test.sh` (modified if useful)
- `taskplane-tasks/CONTEXT.md` (modified if status changes)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Run emulator/device smoke if available, or record exact blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update docs with final smoke status
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `agents.md` — emulator/device smoke instructions
- `taskplane-tasks/CONTEXT.md` — current smoke status

**Check If Affected:**
- `test.sh`

## Completion Criteria

- [ ] Install/launch smoke run or exact blocker documented
- [ ] Commands for future smoke are clear
- [ ] Verification remains green

## Git Commit Convention

Use TP-024 prefix in all commits.

## Do NOT

- Claim emulator pass without evidence
- Add flaky long-running automation
- Skip verification

---

## Amendments (Added During Execution)
