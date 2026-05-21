# Task: TP-020 - Repo Hygiene Docs

**Created:** 2026-05-22
**Size:** S

## Review Level: 1 (Plan Only)

**Assessment:** Documentation/git hygiene only. Low code risk, useful before next pushes.
**Score:** 2/8 — Blast radius: 1, Pattern novelty: 0, Security: 0, Reversibility: 1

## Mission

Clean up post-Taskplane project hygiene: clarify which Taskplane artifacts should be tracked, update `.gitignore` if needed, and document next-batch operating model without removing useful task history.

## Dependencies

- **None**

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — project docs

## Environment

- **Workspace:** repo root
- **Services required:** None

## File Scope

- `.gitignore`
- `agents.md`
- `taskplane-tasks/CONTEXT.md`

## Steps

### Step 0: Preflight
- [ ] Inspect current untracked/tracked Taskplane artifacts
- [ ] Identify generated runtime files vs task history worth tracking

### Step 1: Hygiene docs/gitignore
- [ ] Update `.gitignore` for runtime-only artifacts if needed
- [ ] Document task history/artifact policy in context or agents doc
- [ ] Preserve `PROMPT.md`/`STATUS.md` history unless explicitly excluded by existing conventions
- [ ] Do not delete user/tool directories without approval

### Step 2: Testing & Verification
- [ ] Run FULL test suite: `./test.sh`
- [ ] Run `git status --short` and document remaining expected untracked files
- [ ] Fix doc/script issues caused by this task

### Step 3: Documentation & Delivery
- [ ] Update context with hygiene policy
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — hygiene policy

**Check If Affected:**
- `.gitignore`
- `agents.md`

## Completion Criteria

- [ ] Runtime vs tracked artifacts policy clear
- [ ] Git status expectations clear

## Git Commit Convention

Use TP-020 prefix in all commits.

## Do NOT

- Delete `.pi` or `.antigravitycli` contents without user approval
- Hide important task history
- Skip verification

---

## Amendments (Added During Execution)
