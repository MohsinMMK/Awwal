# Task: TP-022 - Compose Deprecation Cleanup

**Created:** 2026-05-22
**Size:** S

## Review Level: 1 (Plan Only)

**Assessment:** Small Android cleanup replacing deprecated Compose APIs. Low risk, compile-verified.
**Score:** 2/8 — Blast radius: 1, Pattern novelty: 0, Security: 0, Reversibility: 1

## Mission

Remove current Android build deprecation warnings by replacing deprecated Compose APIs with supported equivalents. Keep behavior identical and verify `assembleDebug` stays green.

## Dependencies

- **None**

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — build/test guide

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** Android SDK/JDK already installed locally

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/ui/CognitivePipeline.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/GenerativeUiRenderer.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/google/GoogleWorkspaceCards.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/input/HermesInputBar.kt`

## Steps

### Step 0: Preflight

- [ ] Run or inspect current `assembleDebug` warnings
- [ ] Confirm exact deprecated API sites

### Step 1: Replace deprecated Compose APIs

- [ ] Replace deprecated `Divider` usage with `HorizontalDivider`
- [ ] Replace deprecated `Icons.Filled.Send` with `Icons.AutoMirrored.Filled.Send`
- [ ] Keep visual/interaction behavior unchanged
- [ ] Avoid broad refactors

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/ui/CognitivePipeline.kt` (modified)
- `android-client-shell/src/main/java/com/universal/messenger/ui/GenerativeUiRenderer.kt` (modified)
- `android-client-shell/src/main/java/com/universal/messenger/ui/google/GoogleWorkspaceCards.kt` (modified)
- `android-client-shell/src/main/java/com/universal/messenger/ui/input/HermesInputBar.kt` (modified)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Run `cd android-client-shell && ./gradlew assembleDebug`
- [ ] Confirm previous deprecation warnings are gone or document any remaining warning exactly

### Step 3: Documentation & Delivery

- [ ] Update `taskplane-tasks/CONTEXT.md` only if build status changes
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — only if build status changes

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] `./test.sh` passes
- [ ] `assembleDebug` passes
- [ ] Target deprecation warnings removed

## Git Commit Convention

Use TP-022 prefix in all commits.

## Do NOT

- Change UI behavior
- Add new dependencies
- Skip verification

---

## Amendments (Added During Execution)
