# Task: TP-009 - SDUI Renderer Contract

**Created:** 2026-05-21
**Size:** M

## Review Level: 2 (Plan and Code)

**Assessment:** Defines renderer contract used by multiple card tasks and backend mock. No auth, but interface shape has wide impact.
**Score:** 4/8 — Blast radius: 2, Pattern novelty: 1, Security: 0, Reversibility: 1

## Mission

Create explicit server-driven UI contract for prototype cards: type-safe widget envelope, mock payloads, renderer dispatch, and extension points for Gmail, Calendar, Files/OCR, itinerary, and expense cards.

## Dependencies

- **Task:** TP-001 (Design tokens must exist)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — existing SDUI widget list

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/model/SduiModels.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/GenerativeUiRenderer.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/sdui/*`

## Steps

### Step 0: Preflight

- [ ] Existing `AgentFrame` and `GenerativeUiRenderer` reviewed
- [ ] Current widget names mapped

### Step 1: SDUI contract and dispatch

- [ ] Add type-safe widget envelope/models with stable type names
- [ ] Add mock payload factories for card previews
- [ ] Refactor renderer dispatch to route by widget type cleanly
- [ ] Include graceful unknown-widget fallback

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/model/SduiModels.kt` (new)
- `android-client-shell/src/main/java/com/universal/messenger/ui/sdui/*` (new)
- `android-client-shell/src/main/java/com/universal/messenger/ui/GenerativeUiRenderer.kt` (modified)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if SDUI contract becomes new central path
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — log SDUI model/renderer structure if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] SDUI models and renderer dispatch exist
- [ ] Unknown widget fallback exists
- [ ] Later card tasks have stable contract

## Git Commit Convention

Use TP-009 prefix in all commits.

## Do NOT

- Implement real backend schema negotiation
- Break existing mock widgets without replacement
- Skip verification

---

## Amendments (Added During Execution)
