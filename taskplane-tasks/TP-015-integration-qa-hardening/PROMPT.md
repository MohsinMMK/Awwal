# Task: TP-015 - Integration QA Hardening

**Created:** 2026-05-21
**Size:** M

## Review Level: 2 (Plan and Code)

**Assessment:** Final integration touches multiple outputs, tests, and docs. No auth/data migration, but broad regression risk.
**Score:** 5/8 — Blast radius: 2, Pattern novelty: 1, Security: 0, Reversibility: 2

## Mission

Integrate and harden Android UI prototype after parallel slices land. Ensure chat + agents + streaming + thoughts + input + mock cards + files + states + previews work together as one coherent minimal-pro Hermes MVP.

## Dependencies

- **Task:** TP-012 (Motion polish complete)
- **Task:** TP-013 (Preview gallery complete)
- **Task:** TP-014 (Dev loop updated)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — full feature acceptance guide

## Environment

- **Workspace:** full repo
- **Services required:** Optional local gateway on port 3000

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/**`
- `gateway-orchestrator/server.js`
- `test.sh`
- `agents.md`
- `taskplane-tasks/CONTEXT.md`

## Steps

### Step 0: Preflight

- [ ] All dependencies complete or blockers documented
- [ ] Current git/orch state understood

### Step 1: Integration pass

- [ ] Wire agent picker, input, streaming, thought modes, SDUI cards, file/OCR, and states into coherent chat flow
- [ ] Resolve duplicate models/components created by parallel work
- [ ] Ensure minimal-pro visual consistency across screens
- [ ] Keep local mock path working without backend

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/**` (modified)
- `gateway-orchestrator/server.js` (modified if needed)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or documented blocker remains explicit
- [ ] Verify key preview/demo states exist
- [ ] Fix all failures caused by integration

### Step 3: Documentation & Delivery

- [ ] Update `agents.md` with current MVP behavior if changed
- [ ] Update `taskplane-tasks/CONTEXT.md` current state/tech debt
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `agents.md` — final user-visible testing guide if changed
- `taskplane-tasks/CONTEXT.md` — final current-state and tech debt updates

**Check If Affected:**
- `.pi/taskplane-config.json`

## Completion Criteria

- [ ] Coherent Android UI prototype assembled
- [ ] Mock streaming + cards + files + thought modes work together
- [ ] Verification results clear
- [ ] Docs reflect current state

## Git Commit Convention

Use TP-015 prefix in all commits.

## Do NOT

- Add real OAuth/OCR/LLM scope
- Hide missing build scaffold problems
- Skip full verification

---

## Amendments (Added During Execution)
