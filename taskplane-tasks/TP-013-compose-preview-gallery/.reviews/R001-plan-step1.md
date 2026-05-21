# R001 Plan Review — Step 1 Preview gallery

Verdict: **Needs plan tightening before implementation**

## Findings

1. **No concrete Step 1 implementation plan present.** STATUS only repeats checklist. Need file/object breakdown before coding. Add planned files under `ui/preview/` and exact previews to add.

2. **Coverage risk: Google cards incomplete if only Gmail preview added.** Prompt says “Google cards”; context lists Gmail, calendar conflict/hold, approval. Plan must include all Workspace card variants plus itinerary/expense SDUI if gallery claims card coverage.

3. **Coverage risk: thought modes incomplete.** Plan must preview `Hidden`, `CollapsedLogs`, `LivePipeline`, `FullTimeline`, plus active streaming/error states. Existing `ChatScreenPreview.kt` only covers default/live-ish, empty, loading, error, no-agent.

4. **Fixture ownership unclear.** Put deterministic mock state in `ui/preview/*` (example: `PreviewFixtures.kt`, `ChatPreviewGallery.kt`) and keep production components free of preview-only mutable logic. Reuse `SduiMockPayloads`, `HermesMockOcr*`, `MockAgentCatalog`, `StreamingState`.

5. **Agent picker scope unclear.** Existing agent components have private local previews. Task asks gallery/demo states. Plan should add gallery-visible previews for compact selector and profile selector, maybe selected-agent variants.

6. **Offline/error/no-agent states need explicit screenshots.** Chat timeline always shows `OfflineModeBanner` by default. Plan should include offline-enabled/disabled or mock/offline distinction, stream error, empty, no-agent.

## Required plan shape

- `ui/preview/PreviewFixtures.kt`: shared messages, thoughts, streaming states, SDUI payload list, agent selections.
- `ui/preview/ChatPreviewGallery.kt`: chat empty, normal, streaming, OCR, Google cards, error, offline/no-agent.
- `ui/preview/ThoughtPreviewGallery.kt`: all `ThoughtDisplayMode` modes.
- `ui/preview/AgentPreviewGallery.kt`: compact + profile selectors.
- Optional: keep `ChatScreenPreview.kt` as thin default entrypoint or delegate to gallery fixtures.

## Guardrails

- No backend/SSE/OAuth/file permission dependency.
- No real upload/OCR/storage side effects.
- Preview functions must wrap `UniversalMessengerTheme` and use deterministic data.
- Avoid modifying runtime models unless compile requires it.

## Verdict detail

Current checklist aligns with mission, but not enough to validate Step 1 scope. Add concrete file/preview matrix, then proceed.
