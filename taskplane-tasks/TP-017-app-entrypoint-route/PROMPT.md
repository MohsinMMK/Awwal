# Task: TP-017 - App Entrypoint Route

**Created:** 2026-05-22
**Size:** M

## Review Level: 2 (Plan and Code)

**Assessment:** Wires integrated chat route into app entrypoint. Touches Android runtime startup but no auth/data.
**Score:** 4/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 2

## Mission

Ensure integrated Hermes chat experience is reachable from actual Android app entrypoint, not only previews. Add minimal Activity/application route if missing and wire `ChatIntegrationRoute` or equivalent as primary screen.

## Dependencies

- **None**

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3:**
- `agents.md` — current app architecture

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/AndroidManifest.xml`
- `android-client-shell/src/main/java/com/universal/messenger/MainActivity.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatIntegrationRoute.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt`

## Steps

### Step 0: Preflight
- [ ] Inspect manifest/activity/app entrypoint state
- [ ] Confirm integrated route component API

### Step 1: Wire app entrypoint
- [ ] Add minimal `MainActivity` and manifest if missing
- [ ] Render integrated chat route as app root with Hermes theme
- [ ] Preserve Compose previews
- [ ] Avoid adding real auth/OCR/backend requirement

### Step 2: Testing & Verification
- [ ] Run FULL test suite: `./test.sh`
- [ ] Run Android build if scaffold exists
- [ ] Fix caused failures

### Step 3: Documentation & Delivery
- [ ] Update `agents.md` if launch instructions change
- [ ] Discoveries logged in STATUS.md

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — entrypoint status if changed

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] App has reachable Compose entrypoint for Hermes chat
- [ ] Previews remain available

## Git Commit Convention

Use TP-017 prefix in all commits.

## Do NOT

- Add real auth/OCR/Google scope
- Break preview-only flows
- Skip verification

---

## Amendments (Added During Execution)
