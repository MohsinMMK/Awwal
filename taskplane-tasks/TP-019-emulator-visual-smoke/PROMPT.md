# Task: TP-019 - Emulator Visual Smoke

**Created:** 2026-05-22
**Size:** S

## Review Level: 1 (Plan Only)

**Assessment:** Manual/automated smoke scaffolding for emulator. Low risk, depends on build pass.
**Score:** 2/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 0

## Mission

Create a repeatable Android visual smoke procedure for Hermes prototype. If emulator tooling exists, run/install app; otherwise document exact commands and blockers. Capture checklist for chat shell, agent picker, streaming mock, thoughts, input, files, and Google cards.

## Dependencies

- **Task:** TP-018 (Android build pass/blocker known)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — testing guide

## Environment

- **Workspace:** repo root, `android-client-shell/`
- **Services required:** Android emulator optional

## File Scope

- `agents.md`
- `test.sh`
- `taskplane-tasks/CONTEXT.md`

## Steps

### Step 0: Preflight
- [ ] Check Android SDK/emulator/adb availability
- [ ] Confirm TP-018 build result

### Step 1: Visual smoke checklist
- [ ] Add or update documented emulator smoke checklist
- [ ] Include key MVP surfaces and expected mock behavior
- [ ] Add test script helper only if safe and non-flaky
- [ ] Record actual run result or blocker

### Step 2: Testing & Verification
- [ ] Run FULL test suite: `./test.sh`
- [ ] Run emulator/install command if tooling available
- [ ] Fix caused script/doc issues

### Step 3: Documentation & Delivery
- [ ] Update context with smoke status
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `agents.md` — visual smoke instructions
- `taskplane-tasks/CONTEXT.md` — smoke status

**Check If Affected:**
- `test.sh`

## Completion Criteria

- [ ] Visual smoke path documented and runnable when tooling exists
- [ ] Actual environment status recorded

## Git Commit Convention

Use TP-019 prefix in all commits.

## Do NOT

- Claim emulator pass without running
- Add flaky long-running automation
- Skip verification

---

## Amendments (Added During Execution)
