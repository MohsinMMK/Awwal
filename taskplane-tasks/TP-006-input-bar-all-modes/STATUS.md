# TP-006: Input Bar All Modes — Status

**Current Step:** Step 0: Preflight
**Status:** 🟡 In Progress
**Last Updated:** 2026-05-21
**Review Level:** 1
**Review Counter:** 2
**Iteration:** 1
**Size:** M

---

### Step 0: Preflight
**Status:** 🟨 In Progress

- [x] Chat shell integration point identified
- [x] Existing attachment behavior reviewed

---

### Step 1: Input bar components
**Status:** 🟨 In Progress

Plan after R001:
- Add `model/InputModels.kt` with `InputAttachment`, `InputAttachmentType`, and `InputCommandChip` carrying mock-only display metadata.
- Add `ui/input/HermesInputBar.kt` as single rendered bottom input surface: internal `rememberSaveable` text state for prototype, caller-owned attachments/streaming, public callback `onSend(text: String, attachments: List<InputAttachment>, command: InputCommandChip?)`.
- Add small `ui/input/AttachmentPreviewStrip.kt` and `CommandChipRow.kt` helpers if needed; keep `ChatInputAnchor` as compatibility delegate or replace `ChatShell` bottom bar so duplicate bars never render.
- Send trims text, ignores blank send without attachments, handles IME/send icon, clears text after accepted send, disables while streaming.
- Mock attachment add cycles deterministic attachments, preview chips show type/name/size/status/accent and remove action with accessible labels.
- Voice button stays mock-only: no permissions/recorder APIs; disabled while streaming and click emits mock callback/label.
- Command chips: Email, Calendar, OCR, Expense/Files insert canned prompt into text field and pass selected chip into next send.
- Preview coverage in `ChatScreenPreview.kt`: normal usable input and empty/streaming/attached states where practical.

- [x] Text input with send callback added
- [x] Mock attachment selector and preview chips added
- [x] Voice mock button added
- [x] Command chips added

---

### Step 2: Testing & Verification
**Status:** ⬜ Not Started

- [ ] FULL test suite passing
- [ ] Android build passes or blocker documented
- [ ] All failures fixed

---

### Step 3: Documentation & Delivery
**Status:** ⬜ Not Started

- [ ] Context updated if needed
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
| 2026-05-21 18:35 | Task started | Runtime V2 lane-runner execution |
| 2026-05-21 18:35 | Step 0 started | Preflight |

---

## Blockers

*None*
| 2026-05-21 18:36 | Review R001 | plan Step 1: REVISE |
| 2026-05-21 18:37 | Review R002 | plan Step 1: APPROVE |
