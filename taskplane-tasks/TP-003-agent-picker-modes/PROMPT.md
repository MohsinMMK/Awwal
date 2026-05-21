# Task: TP-003 - Agent Picker Modes

**Created:** 2026-05-21
**Size:** M

## Review Level: 1 (Plan Only)

**Assessment:** Adds UI/model slice for adaptive agent selection. Single Android feature area, reversible.
**Score:** 3/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 1

## Mission

Implement adaptive agent picker for Hermes. Picker should support compact chips, bottom-sheet/profile-card style selection, and task-aware display choices so UI can choose pattern according to work context.

## Dependencies

- **Task:** TP-001 (Design tokens must exist)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — agent hub intent

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/db/AgentEntity.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/agents/*`
- `android-client-shell/src/main/java/com/universal/messenger/model/AgentFrame.kt`

## Steps

### Step 0: Preflight

- [ ] Existing agent model/storage reviewed
- [ ] TP-001 tokens available or blocker documented

### Step 1: Agent picker components

- [ ] Add mock agent catalog for Hermes, OpenClaw, Aether plus task tags
- [ ] Add compact chip selector component
- [ ] Add expanded/profile-card selector component or bottom-sheet-ready content
- [ ] Expose simple selected-agent state callback API

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/ui/agents/*` (new)
- `android-client-shell/src/main/java/com/universal/messenger/model/AgentFrame.kt` (modified if needed)
- `android-client-shell/src/main/java/com/universal/messenger/db/AgentEntity.kt` (modified if needed)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if new agent component path matters
- [ ] Check `agents.md` if agent docs stale
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — log agent picker structure if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Adaptive picker components compile/preview or blocker documented
- [ ] Selection API usable by chat shell

## Git Commit Convention

Use TP-003 prefix in all commits.

## Do NOT

- Add real agent backend
- Rewrite chat screen beyond integration hooks if needed
- Skip verification

---

## Amendments (Added During Execution)
