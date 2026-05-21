# Task: TP-005 - Thought Display Modes

**Created:** 2026-05-21
**Size:** M

## Review Level: 1 (Plan Only)

**Assessment:** UI-only thought visibility controls. Reversible, no sensitive reasoning exposure beyond mock activity logs.
**Score:** 3/8 — Blast radius: 1, Pattern novelty: 1, Security: 1, Reversibility: 0

## Mission

Implement user-selectable thought/activity visibility modes for Hermes: Hidden, Collapsed Logs, Live Pipeline, Full Timeline. Use mock process logs, not real chain-of-thought.

## Dependencies

- **Task:** TP-002 (Chat shell must exist)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — cognitive pipeline feature intent

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/ui/CognitivePipeline.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/thoughts/*`
- `android-client-shell/src/main/java/com/universal/messenger/model/ThoughtDisplayMode.kt`
- `android-client-shell/src/main/java/com/universal/messenger/db/ThoughtEntity.kt`

## Steps

### Step 0: Preflight

- [ ] Existing cognitive pipeline and thought entity reviewed
- [ ] Mock-only activity-log boundary understood

### Step 1: Thought mode model and UI

- [ ] Add `ThoughtDisplayMode` enum/model with four requested modes
- [ ] Add selector/control UI for mode choice
- [ ] Render mock activity logs according to selected mode
- [ ] Ensure labels avoid exposing real hidden reasoning as chain-of-thought

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/model/ThoughtDisplayMode.kt` (new)
- `android-client-shell/src/main/java/com/universal/messenger/ui/thoughts/*` (new)
- `android-client-shell/src/main/java/com/universal/messenger/ui/CognitivePipeline.kt` (modified)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if thought-mode architecture changes
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — log thought mode structure if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Four thought visibility modes exist
- [ ] Mock logs render per mode
- [ ] No real chain-of-thought wording introduced

## Git Commit Convention

Use TP-005 prefix in all commits.

## Do NOT

- Render hidden model reasoning
- Add backend dependency
- Skip verification

---

## Amendments (Added During Execution)
