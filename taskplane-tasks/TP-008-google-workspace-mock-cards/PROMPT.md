# Task: TP-008 - Google Workspace Mock Cards

**Created:** 2026-05-21
**Size:** M

## Review Level: 1 (Plan Only)

**Assessment:** Mock Google card UI only. No OAuth or writes, but action affordances need clear fake states.
**Score:** 3/8 — Blast radius: 1, Pattern novelty: 1, Security: 1, Reversibility: 0

## Mission

Add mock Google Workspace cards for solo operator flows: Gmail list, Calendar event/conflict, and approval/action cards. Keep all actions simulated with clear confirmations.

## Dependencies

- **Task:** TP-009 (SDUI contract should define card types)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — Google Workspace testing guide and widget intent

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/ui/google/*`
- `android-client-shell/src/main/java/com/universal/messenger/model/GoogleWorkspaceModels.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/GenerativeUiRenderer.kt`

## Steps

### Step 0: Preflight

- [ ] Existing renderer widget types reviewed
- [ ] Mock-only card/action boundary confirmed

### Step 1: Google mock card components

- [ ] Add Gmail list/card models and UI
- [ ] Add Calendar event/conflict card models and UI
- [ ] Add mock action/approval card state and confirmation text
- [ ] Integrate with renderer contract without real OAuth

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/ui/google/*` (new)
- `android-client-shell/src/main/java/com/universal/messenger/model/GoogleWorkspaceModels.kt` (new)
- `android-client-shell/src/main/java/com/universal/messenger/ui/GenerativeUiRenderer.kt` (modified)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if Google card structure changes
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — log card component structure if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Gmail, Calendar, and action cards render from mocks
- [ ] All actions clearly simulated
- [ ] No OAuth added

## Git Commit Convention

Use TP-008 prefix in all commits.

## Do NOT

- Add real Google OAuth/API calls
- Add real email/calendar writes
- Skip verification

---

## Amendments (Added During Execution)
