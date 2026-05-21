# Task: TP-006 - Input Bar All Modes

**Created:** 2026-05-21
**Size:** M

## Review Level: 1 (Plan Only)

**Assessment:** UI input surface only, but central interaction path. Reversible and mock-only.
**Score:** 3/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 1

## Mission

Build all requested input capabilities for prototype: text send, mock attachment button/preview strip, voice mock affordance, and command chips for Google/Files/OCR style prompts.

## Dependencies

- **Task:** TP-002 (Chat shell must exist)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — attachment and command intent

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/ui/input/*`
- `android-client-shell/src/main/java/com/universal/messenger/model/InputModels.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt`

## Steps

### Step 0: Preflight

- [ ] Chat shell integration point identified
- [ ] Existing attachment behavior reviewed

### Step 1: Input bar components

- [ ] Add text input with send callback and disabled/streaming state
- [ ] Add mock attachment selector and preview chips/strip
- [ ] Add voice mock button with clear disabled/mock behavior
- [ ] Add command chips for Email, Calendar, OCR, Expense/Files

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/ui/input/*` (new)
- `android-client-shell/src/main/java/com/universal/messenger/model/InputModels.kt` (new)
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt` (modified if needed)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if input component path matters
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — log input component structure if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Text, attachments, voice mock, and command chips visible/usable
- [ ] Send callback ready for streaming task integration

## Git Commit Convention

Use TP-006 prefix in all commits.

## Do NOT

- Implement real voice recording
- Implement real file picker/OCR service
- Skip verification

---

## Amendments (Added During Execution)
