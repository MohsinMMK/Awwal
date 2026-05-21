# Task: TP-013 - Compose Preview Gallery

**Created:** 2026-05-21
**Size:** M

## Review Level: 1 (Plan Only)

**Assessment:** Preview/demo surface only. Wide component references but low runtime risk.
**Score:** 2/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 0

## Mission

Create Compose preview gallery/demo states for fast visual iteration: chat empty, streaming, file OCR, Google cards, thought modes, agent picker, and error/offline states.

## Dependencies

- **Task:** TP-003 (Agent picker components)
- **Task:** TP-007 (File/OCR mock flow)
- **Task:** TP-008 (Google mock cards)
- **Task:** TP-011 (State surfaces)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — feature list for preview coverage

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/ui/preview/*`
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt`

## Steps

### Step 0: Preflight

- [ ] Available components and mock factories reviewed
- [ ] Missing upstream task outputs documented as blockers if absent

### Step 1: Preview gallery

- [ ] Add preview data fixtures for core chat states
- [ ] Add previews for thought modes and streaming states
- [ ] Add previews for Google cards and File/OCR cards
- [ ] Add previews for agent picker and error/offline states

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/ui/preview/*` (new)
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt` (modified if needed)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if preview paths matter
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — log preview gallery if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Preview coverage exists for all MVP modes
- [ ] Designers/devs can inspect prototype without backend

## Git Commit Convention

Use TP-013 prefix in all commits.

## Do NOT

- Add real backend dependency
- Skip missing-output blockers
- Skip verification

---

## Amendments (Added During Execution)
