# Plan Review: TP-015 Step 1 — Integration pass

Verdict: **Approved to implement**

## Why

R001 gaps now covered enough for Step 1:

- Integration sequence defined: inventory → mapper → wiring → preview/mock preservation → gateway only if envelope mismatch.
- State ownership assigned: route/shell owns UI-local controls; `ChatViewModel` owns persisted messages/thoughts and streaming lifecycle.
- Canonical model choices named: `ChatMessage`, `ChatMessageUi`, UI-only agent catalog, `SduiEnvelope`/`SduiWidgetType`.
- Mock/offline path explicit: preserve `MockStreamSource`, mock fixtures, no mandatory backend.
- Non-goals explicit: no real OAuth/OCR/LLM, no hidden Gradle scaffold problems.
- Step 1 acceptance checks concrete enough: agent switch, send/stream/final response, keyword card, attachment OCR, offline banner, no-agent state.

## Remaining cautions during implementation

1. Keep adapter narrow. Avoid merging persistence/domain and Compose UI models unless needed.
2. Do not route send/actions through gateway-only path. Local mock fallback must remain default-safe.
3. Gateway edit only with proven SDUI envelope mismatch. Otherwise leave backend untouched for Step 1.
4. Record any newly discovered duplicate contracts in STATUS.md Discoveries, not only code comments.
5. If Gradle scaffold still missing, do not claim build verification; Step 2 must document blocker.

## Required before coding starts

None. Current plan sufficient for scoped integration pass.
