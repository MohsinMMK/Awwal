# Task: TP-012 - Motion Scroll Polish

**Created:** 2026-05-21
**Size:** M

## Review Level: 1 (Plan Only)

**Assessment:** UI polish across timeline/header/FAB. No data risk, but touches integrated visual behavior.
**Score:** 3/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 1

## Mission

Polish timeline motion for minimal-pro Hermes: organic entry animation, smooth scroll-to-bottom behavior, header state on scroll, and restrained return-to-bottom FAB.

## Dependencies

- **Task:** TP-002 (Chat shell must exist)
- **Task:** TP-004 (Streaming behavior must exist)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — scroll animation feature intent

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/ui/motion/*`
- `android-client-shell/src/main/java/com/universal/messenger/ui/chat/*`
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt`

## Steps

### Step 0: Preflight

- [ ] Chat timeline structure reviewed
- [ ] Animation APIs/imports available or blockers documented

### Step 1: Timeline motion and scroll polish

- [ ] Add message/card entry transitions that stay subtle
- [ ] Add return-to-bottom affordance when scrolled away
- [ ] Add header/background scroll state treatment if feasible
- [ ] Keep animations accessible and not excessive

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/ui/motion/*` (new)
- `android-client-shell/src/main/java/com/universal/messenger/ui/chat/*` (modified)
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt` (modified if needed)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if motion utility paths matter
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — log motion helpers if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Timeline has subtle entry motion
- [ ] Scroll-to-bottom behavior works or blocker documented
- [ ] Motion stays minimal-pro

## Git Commit Convention

Use TP-012 prefix in all commits.

## Do NOT

- Add flashy/cyber effects
- Break streaming readability
- Skip verification

---

## Amendments (Added During Execution)
