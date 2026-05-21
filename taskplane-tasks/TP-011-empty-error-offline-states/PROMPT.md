# Task: TP-011 - Empty Error Offline States

**Created:** 2026-05-21
**Size:** S

## Review Level: 1 (Plan Only)

**Assessment:** UI state polish and copy. Low risk, but visible UX impact.
**Score:** 2/8 — Blast radius: 1, Pattern novelty: 0, Security: 0, Reversibility: 1

## Mission

Add polished state surfaces for empty timeline, streaming error, offline/mock mode, and no-agent-selected cases. States should help solo operator understand what to do next.

## Dependencies

- **Task:** TP-002 (Chat shell must exist)
- **Task:** TP-004 (Streaming state model must exist)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — UX feature intent

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/ui/states/*`
- `android-client-shell/src/main/java/com/universal/messenger/model/UiStateModels.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt`

## Steps

### Step 0: Preflight

- [ ] Existing chat state and errors reviewed
- [ ] TP-004 state names available or blocker documented

### Step 1: State surfaces

- [ ] Add empty timeline state with command suggestions
- [ ] Add streaming error/retry state
- [ ] Add offline/mock mode banner or subtle status
- [ ] Add no-agent-selected placeholder if applicable

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/ui/states/*` (new)
- `android-client-shell/src/main/java/com/universal/messenger/model/UiStateModels.kt` (new/modified)
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt` (modified if needed)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if state component path matters
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — log state component structure if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Empty/error/offline states render with clear copy
- [ ] States are preview/test friendly

## Git Commit Convention

Use TP-011 prefix in all commits.

## Do NOT

- Add real network detection beyond current prototype needs
- Rewrite streaming engine
- Skip verification

---

## Amendments (Added During Execution)
