# R001 Plan Review — Step 1: File/OCR mock UI and data

## Verdict
Approved with required adjustments.

## Must adjust before/while implementing

1. Avoid duplicate attachment model/badge work.
   - Existing `model/InputModels.kt` already has `InputAttachmentType`, `InputAttachment`, and `HermesMockAttachments` for image/PDF/sheet.
   - Existing `ui/input/AttachmentPreviewStrip.kt` already renders badges/previews.
   - Plan should reuse/extend these or map from new OCR models, not fork separate incompatible file types.

2. Respect current SDUI contract.
   - `model/SduiModels.kt` already defines `SduiWidgetType.FileOcrCard` and `SduiFileOcrPayload`.
   - `ui/GenerativeUiRenderer.kt` already dispatches `file_ocr_card` and renders basic OCR card.
   - Plan should decide: improve existing branch or extract to `ui/files/`, not add second renderer path.

3. Define `FileOcrModels.kt` as mock OCR domain, not replacement input model.
   - Include mock files: receipt image, itinerary PDF, expense sheet.
   - Include OCR step data convertible to `ThoughtFramePayload` (`state`, `activity`, `thought`, `connector`).
   - Include summary payload/card data convertible to existing `file_ocr_card` schema.

4. Integration path missing.
   - Components/data need visible use in preview or chat shell; otherwise completion criteria cannot be proven.
   - If touching `ChatScreenPreview.kt` or `ChatTimeline.kt` needed, update scope/status. Current file scope may be too narrow for usable demo.

5. Mock-only boundary must be explicit in names/comments.
   - No file picker, upload, storage, OCR SDK, permissions, or network calls.
   - Use deterministic mock data only.

## Suggested Step 1 shape

- Add `model/FileOcrModels.kt` with:
  - `MockOcrFile`, `MockOcrFileKind`, `MockOcrStep`, `MockOcrSummary`
  - `HermesMockOcrFiles`, `HermesMockOcrThoughts`, `HermesMockOcrSummaryPayload`
  - adapters to `InputAttachment` / `ThoughtFramePayload` / SDUI `JsonObject` if needed
- Add `ui/files/*` with polished OCR-specific cards/badges, but reuse Hermes tokens and existing input attachment concepts.
- Refactor/enhance `RenderFileOcrCard` to delegate to `ui/files` component if appropriate.
- Wire preview/demo path so reviewer can see badges, OCR activity, and summary card together.

## Risks

- Duplicate models cause drift between input attachments and OCR files.
- Renderer branch already exists; careless add may create dead code.
- Step 1 claims OCR pipeline, but without preview/timeline wiring it remains untestable.

## Final note

Plan fits task intent if adjusted to existing TP-006/TP-005/TP-009 structures. Proceed, but reuse current contracts first.
