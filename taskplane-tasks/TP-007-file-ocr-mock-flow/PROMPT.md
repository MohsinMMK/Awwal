# Task: TP-007 - File OCR Mock Flow

**Created:** 2026-05-21
**Size:** M

## Review Level: 1 (Plan Only)

**Assessment:** Mock-only files/OCR UX. Touches models and UI, no real upload or sensitive processing.
**Score:** 3/8 — Blast radius: 1, Pattern novelty: 1, Security: 1, Reversibility: 0

## Mission

Implement mock Files/OCR flow: file badges for image/PDF/sheet, staged processing activity, and extracted summary card. User wants mock only, polished enough to prove UX.

## Dependencies

- **Task:** TP-006 (Input attachment surface must exist)
- **Task:** TP-005 (Thought display modes must exist)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — multi-modal attachment feature intent

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/ui/files/*`
- `android-client-shell/src/main/java/com/universal/messenger/model/FileOcrModels.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/GenerativeUiRenderer.kt`

## Steps

### Step 0: Preflight

- [ ] Existing attachment and SDUI renderer code reviewed
- [ ] Mock-only boundary confirmed

### Step 1: File/OCR mock UI and data

- [ ] Add mock file models for receipt image, itinerary PDF, expense sheet
- [ ] Add file badge/preview components with minimal-pro styling
- [ ] Add OCR activity steps compatible with thought display modes
- [ ] Add extracted summary/result card component or renderer branch

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/ui/files/*` (new)
- `android-client-shell/src/main/java/com/universal/messenger/model/FileOcrModels.kt` (new)
- `android-client-shell/src/main/java/com/universal/messenger/ui/GenerativeUiRenderer.kt` (modified if needed)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if file/OCR structure changes
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — log file/OCR component structure if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Mock files show polished badges/previews
- [ ] Mock OCR pipeline produces activity and summary card
- [ ] No real OCR/upload added

## Git Commit Convention

Use TP-007 prefix in all commits.

## Do NOT

- Add real OCR service
- Add real file upload/storage
- Skip verification

---

## Amendments (Added During Execution)
