# TP-015: Integration QA Hardening — Status

**Current Step:** Step 2: Testing & Verification
**Status:** 🟡 In Progress
**Last Updated:** 2026-05-21
**Review Level:** 2
**Review Counter:** 10
**Iteration:** 1
**Size:** M

---

### Step 0: Preflight
**Status:** ✅ Complete

- [x] All dependencies complete or blockers documented
- [x] Current git/orch state understood

---

### Step 1: Integration pass
**Status:** ✅ Complete

- [x] Inventory current contracts and identify owners for state/data flow
- [x] Agent picker, input, streaming, thoughts, cards, files, and states wired together via `ChatUiState` → `ChatShell` adapter
- [x] Duplicate models/components resolved with canonical owners and compatibility shims kept minimal
- [x] Minimal-pro consistency enforced
- [x] Local mock path works without backend, preserving `MockStreamSource` fallback and mock fixtures
- [x] Step 1 smoke checks pass: imports, preview fixtures, local send/card/OCR/no-agent/offline states
- [x] R003: wire `ChatIntegrationRoute` into reachable preview/demo entrypoint
- [x] R003: clear sent attachments after send to avoid repeated OCR
- [x] R004: preserve SDUI card order within chat timeline
- [x] R005: make SDUI timeline keys unique for repeated card ids
- [x] R005: clear transient card/thought/error state on agent switch
- [x] R006: make integrated route own add/remove/clear mock attachment state
- [x] R007: make legacy SDUI card list keys unique

**Plan additions from R001:**
- Sequence: inventory contracts; build `ChatUiState` mapper to `ChatShell` props; wire agent callbacks/input/attachments/thought selector/streaming/SDUI + OCR cards; preserve preview fixtures and local mock stream defaults; modify gateway only for SDUI envelope mismatch.
- State ownership: route/shell owns selected agent, attachments, thought display mode, and local preview controls; `ChatViewModel` owns persisted messages/thoughts and streaming lifecycle; UI state models carry offline/error/no-agent surfaces.
- Canonical models: `ChatMessage` remains persistence/domain source; `ChatMessageUi` remains Compose timeline surface; agent picker catalog remains UI-only; `SduiEnvelope`/`SduiWidgetType` remain card contract with raw JSON only as compatibility payload.
- Non-goals: no real OAuth/OCR/LLM, no mandatory backend, no hiding missing Gradle scaffold.
- Acceptance: agent switch updates timeline; send renders user + streaming + final agent text; keyword card renders; attachment mock renders OCR thoughts/card; offline mock banner and no-agent state remain reachable.

---

### Step 2: Testing & Verification
**Status:** 🟨 In Progress

- [x] FULL test suite passing
- [x] Android build passes or blocker documented
- [x] Key preview/demo states verified
- [x] All failures fixed
- [ ] R010: document verification evidence and repair STATUS review/blocker structure

---

### Step 3: Documentation & Delivery
**Status:** ⬜ Not Started

- [ ] `agents.md` updated if needed
- [ ] `taskplane-tasks/CONTEXT.md` updated
- [ ] Discoveries logged

---

## Reviews

| # | Type | Step | Verdict | File |
|---|------|------|---------|------|

---

## Discoveries

| Discovery | Disposition | Location |
|-----------|-------------|----------|

---

## Execution Log

| Timestamp | Action | Outcome |
|-----------|--------|---------|
| 2026-05-21 | Task staged | PROMPT.md and STATUS.md created |
| 2026-05-21 19:16 | Task started | Runtime V2 lane-runner execution |
| 2026-05-21 19:16 | Step 0 started | Preflight |

---

## Blockers

- Android build cannot run: `android-client-shell/gradlew` and settings scaffold missing. Tried `cd android-client-shell && ./gradlew assembleDebug`; shell reported missing wrapper/scaffold. Existing TP-001 context tracks restore need.
| 2026-05-21 19:18 | Review R001 | plan Step 1: REVISE |
| 2026-05-21 19:18 | Review R002 | plan Step 1: APPROVE |
| 2026-05-21 19:26 | Review R003 | code Step 1: REVISE |
| 2026-05-21 19:31 | Review R004 | code Step 1: REVISE |
| 2026-05-21 19:33 | Review R005 | code Step 1: REVISE |
| 2026-05-21 19:35 | Review R006 | code Step 1: REVISE |
| 2026-05-21 19:38 | Review R007 | code Step 1: REVISE |
| 2026-05-21 19:40 | Review R008 | code Step 1: APPROVE |
| 2026-05-21 19:40 | Review R009 | plan Step 2: APPROVE |
| 2026-05-21 19:42 | Review R010 | code Step 2: REVISE |
