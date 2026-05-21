# Task: TP-014 - Test Script and Dev Loop

**Created:** 2026-05-21
**Size:** S

## Review Level: 1 (Plan Only)

**Assessment:** Test/dev script changes affect developer workflow but not product runtime. Reversible.
**Score:** 2/8 — Blast radius: 1, Pattern novelty: 0, Security: 0, Reversibility: 1

## Mission

Make prototype verification fast and honest. Update `test.sh` or supporting docs to check gateway health, sample SSE, and Android build availability without pretending missing Gradle scaffold passes.

## Dependencies

- **Task:** TP-010 (Hybrid gateway path known)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — current testing guide

## Environment

- **Workspace:** repo root, `gateway-orchestrator/`, `android-client-shell/`
- **Services required:** Optional local gateway on port 3000

## File Scope

- `test.sh`
- `agents.md`
- `taskplane-tasks/CONTEXT.md`

## Steps

### Step 0: Preflight

- [ ] Existing `test.sh` behavior reviewed
- [ ] Current Android build scaffold checked

### Step 1: Fast dev verification loop

- [ ] Update `test.sh` to clearly report gateway/SSE status
- [ ] Add Android build availability check with actionable missing-scaffold message
- [ ] Keep script safe and non-destructive
- [ ] Update docs if test command UX changes

**Artifacts:**
- `test.sh` (modified)
- `agents.md` (modified if needed)
- `taskplane-tasks/CONTEXT.md` (modified if discovery logged)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Verify script output is clear when gateway is running and when Android build tool missing
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update `agents.md` if testing instructions changed
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `agents.md` — update testing instructions if script behavior changes

**Check If Affected:**
- `taskplane-tasks/CONTEXT.md`

## Completion Criteria

- [ ] `test.sh` gives clear pass/warn/fail signals
- [ ] Android build availability is explicit
- [ ] Docs not stale

## Git Commit Convention

Use TP-014 prefix in all commits.

## Do NOT

- Hide failures as success
- Start long-running servers without cleanup guidance
- Skip verification

---

## Amendments (Added During Execution)
