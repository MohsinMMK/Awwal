# Plan Review: TP-006 Step 1 — Input bar components

Verdict: **Changes requested before implementation**

## Findings

1. **No concrete Step 1 plan present**  
   `STATUS.md` only marks Step 1 not started and repeats checklist. Missing component API, state ownership, file names, integration path, and preview behavior. Need enough detail to prevent drift.

2. **Existing integration point must be handled explicitly**  
   `ChatShell` bottom bar currently calls `ui/chat/ChatInputAnchor.kt`, which is placeholder-only text plus add/send icons. Step plan should say whether new `ui/input/*` replaces `ChatInputAnchor`, wraps it, or leaves thin compatibility delegate. Avoid duplicate input bars.

3. **Send contract underspecified**  
   Requirement says “text input with send callback and disabled/streaming state.” Plan should define callback like `onSend(text: String, attachments: List<InputAttachment>, command: InputCommand?)` or equivalent, plus blank-text behavior, trimming, Enter/IME send, and clearing input after successful send.

4. **Attachment mock behavior needs model + UX details**  
   Plan should include `InputModels.kt` models for mock attachments: id, display name, type, size/status/icon/accent. Include add behavior, preview strip layout, remove action, max count or cycling behavior. Must stay mock-only; no real picker/OCR.

5. **Voice affordance must be visibly mock/disabled**  
   Plan should define exact behavior: disabled button, tooltip/text/semantic label, or click emits mock notice. Must avoid microphone permission, recorder APIs, or real audio state.

6. **Command chips need output contract**  
   Plan should list chips: Email, Calendar, OCR, Expense/Files. Define whether chip inserts prompt text, sends immediately, or calls `onCommandSelected`. Best prototype path: chips emit canned prompt into text field or callback, preserving send integration.

7. **Preview and disabled states missing**  
   Need previews or preview states for normal, streaming/disabled, attachments selected, and empty input. `ChatScreenPreview.kt` is in scope, so plan should update it to show all modes.

8. **Verification plan must account known blocker**  
   `CONTEXT.md` says Gradle wrapper/scaffold missing. Step 2 should still run `./test.sh` if possible and document Android build blocker rather than claiming build pass.

## Required plan additions

- Define `ui/input/` files and public composable API.
- Define `model/InputModels.kt` data types/enums.
- Define state ownership: caller-owned vs internal `rememberSaveable` for preview.
- Define integration path from `ChatShell`/`ChatInputAnchor` to new input bar.
- Define mock attachment, voice, command chip behavior.
- Define accessibility labels for add/remove/send/voice/chips.
- Define preview coverage and verification commands/blockers.

## Suggested shape

- `InputModels.kt`: `InputAttachment`, `InputAttachmentType`, `InputCommandChip`.
- `ui/input/HermesInputBar.kt`: text field, command chip row, attachment strip, add/send/voice buttons.
- `ui/input/AttachmentPreviewStrip.kt`, `CommandChipRow.kt` if split improves readability.
- `ChatShell`: accept input callbacks/state or bottomBar slot; render `HermesInputBar` once.
- `ChatScreenPreview`: keep mock state, canned attachments, and callbacks.
