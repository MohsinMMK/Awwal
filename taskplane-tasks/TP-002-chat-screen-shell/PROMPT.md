# Task: TP-002 - Chat Screen Shell

**Created:** 2026-05-21
**Size:** M

## Review Level: 1 (Plan Only)

**Assessment:** Main screen composition affects UI structure but stays mock/prototype. No security or data migration.
**Score:** 3/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 1

## Canonical Task Folder

```
taskplane-tasks/TP-002-chat-screen-shell/
├── PROMPT.md
├── STATUS.md
├── .reviews/
└── .DONE
```

## Mission

Build clean Android chat screen shell for solo operator Hermes: header, timeline container, input anchor, and mock message layout. Keep components modular so later tasks can plug agents, streaming, thoughts, files, and cards without merge-heavy rewrites.

## Dependencies

- **Task:** TP-001 (Design tokens must exist)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — current UI feature map

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/chat/*`

## Steps

### Step 0: Preflight

- [ ] Confirm chat UI entrypoint and theme usage
- [ ] Confirm TP-001 tokens are available or document blocker

### Step 1: Compose shell and timeline foundation

- [ ] Create modular chat scaffold/header/timeline components under `ui/chat/` or equivalent
- [ ] Preserve existing preview entrypoint while moving reusable pieces out of monolith where safe
- [ ] Render user/assistant mock bubbles with minimal-pro spacing and empty state placeholder
- [ ] Run targeted compile/check if available

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt` (modified)
- `android-client-shell/src/main/java/com/universal/messenger/ui/chat/*` (new)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix all failures caused by this task

### Step 3: Documentation & Delivery

- [ ] Update `taskplane-tasks/CONTEXT.md` if chat structure changes
- [ ] Check `agents.md` if feature docs stale
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — note new chat component locations if meaningful

**Check If Affected:**
- `agents.md` — update only if user-facing feature docs change

## Completion Criteria

- [ ] Chat shell renders mock timeline
- [ ] Components ready for later slices
- [ ] Verification completed

## Git Commit Convention

Use TP-002 prefix in all commits.

## Do NOT

- Implement real backend/OAuth/OCR
- Own streaming, input, agent picker, or cards beyond placeholders
- Skip verification

---

## Amendments (Added During Execution)
