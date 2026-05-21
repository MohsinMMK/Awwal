# Task: TP-001 - Design System Foundation

**Created:** 2026-05-21
**Size:** M

## Review Level: 1 (Plan Only)

**Assessment:** UI foundation touches theme files only, no auth/data migration. Needs plan review because visual direction affects many later tasks.
**Score:** 3/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 1

## Canonical Task Folder

```
taskplane-tasks/TP-001-design-system-foundation/
├── PROMPT.md
├── STATUS.md
├── .reviews/
└── .DONE
```

## Mission

Create minimal-pro Hermes design system foundation for Android Compose: restrained color tokens, typography, shape/elevation helpers, and preview-ready theme defaults. This enables later UI tasks to build fast without debating visual basics.

## Dependencies

- **None**

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — project architecture and current feature intent

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/ui/theme/Color.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/theme/Theme.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/theme/Type.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/theme/HermesTokens.kt`

## Steps

### Step 0: Preflight

- [ ] Required theme files exist or missing files are documented
- [ ] Existing theme API understood

### Step 1: Define minimal-pro tokens

- [ ] Add/adjust Hermes color, spacing, radius, surface, border, and motion-duration tokens
- [ ] Keep palette minimal-pro, not cyber/luxury-heavy
- [ ] Add preview-safe light/dark defaults if current theme allows
- [ ] Run targeted compile/check if available

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/ui/theme/Color.kt` (modified)
- `android-client-shell/src/main/java/com/universal/messenger/ui/theme/Theme.kt` (modified)
- `android-client-shell/src/main/java/com/universal/messenger/ui/theme/Type.kt` (modified)
- `android-client-shell/src/main/java/com/universal/messenger/ui/theme/HermesTokens.kt` (new)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document missing wrapper/scaffold in STATUS.md
- [ ] Fix all failures caused by this task

### Step 3: Documentation & Delivery

- [ ] Update `taskplane-tasks/CONTEXT.md` if theme architecture changes
- [ ] Review `agents.md` if feature docs become stale
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — add discovery if theme structure changes

**Check If Affected:**
- `agents.md` — update only if public feature description changes

## Completion Criteria

- [ ] Theme tokens exist and compile or blocker documented
- [ ] Minimal-pro direction encoded in code
- [ ] Verification completed

## Git Commit Convention

Commits happen at step boundaries and MUST include task ID:
- `feat(TP-001): complete Step N — description`
- `fix(TP-001): description`
- `test(TP-001): description`
- `hydrate: TP-001 expand Step N checkboxes`

## Do NOT

- Add real OAuth/OCR work
- Rewrite chat screen
- Skip verification
- Commit without TP-001 prefix

---

## Amendments (Added During Execution)
