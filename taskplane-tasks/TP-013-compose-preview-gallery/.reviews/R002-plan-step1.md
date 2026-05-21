# R002 Plan Review — Step 1 Preview gallery

Verdict: **Approved with minor guardrails**

## Assessment

Updated Step 1 plan now has concrete files and preview matrix. R001 blockers mostly resolved:

- `ui/preview/PreviewFixtures.kt` owns deterministic fixture state.
- `ChatPreviewGallery.kt`, `ThoughtPreviewGallery.kt`, `AgentPreviewGallery.kt` split matches task scope.
- Matrix covers chat empty/normal/streaming/OCR, all thought modes, Google cards, itinerary/expense, agent picker, offline/error/no-agent.

## Required guardrails during implementation

1. **Render non-chat SDUI cards directly.** `ChatShell` only accepts `flightPayload` and `fileOcrPayload`. Gmail/calendar/approval/itinerary/expense previews should use `GenerativeUiRenderer` in card gallery, or add preview-only wrapper. Avoid broad runtime API changes just for gallery.

2. **Reuse existing mocks.** Use `SduiMockPayloads`, `HermesMockAttachments`, `HermesMockOcrSummaryPayload`, `HermesMockOcrThoughts`, `MockAgentCatalog`, and `ThoughtDisplayMode`. Do not duplicate payload schemas by hand.

3. **All previews themed and deterministic.** Wrap every preview in `UniversalMessengerTheme`; no mutable attach/send logic needed in gallery fixtures unless preview demonstrates interaction affordance.

4. **Thought modes exact.** Include `Hidden`, `CollapsedLogs`, `LivePipeline`, `FullTimeline`, plus streaming loading/text/error examples.

5. **State surfaces explicit.** Include offline banner, stream error card, empty timeline, no-agent placeholder. Note current `ChatTimeline` shows offline banner by default, so if “online” contrast desired, fixture must pass disabled/online `OfflineModeState` if model supports it.

## Verdict detail

Plan now sufficient for Level 1 plan review. Proceed to Step 1 implementation, keeping changes within preview scope unless compile requires tiny compatibility updates.
