# Plan Review: TP-011 Step 1 — State surfaces

Verdict: **Request changes**

Plan too thin. STATUS lists target states only, not implementation approach. Existing code already has `ui/chat/EmptyTimelinePlaceholder.kt`, `StreamingState.Error`, and `ChatTimeline` owns empty rendering. Step plan must say how new `ui/states/*` surfaces integrate without duplicating stale placeholder.

Required plan fixes:

- Define state model shape in `model/UiStateModels.kt`: empty, streaming error, offline/mock banner, no-agent-selected. Keep UI-only, preview-safe.
- Specify integration points:
  - `ChatTimeline`: replace current `EmptyTimelinePlaceholder()` path or delegate to new state component.
  - `ChatShell`: expose banner/placeholder inputs if offline/no-agent surfaces live outside timeline.
  - `ChatScreenPreview`: add previews for empty, error retry, offline/mock, no-agent.
- Error retry plan missing. Need callback surface, e.g. `onRetryStreaming`, and render when `StreamingState.Error` or `ChatUiState.error` present.
- Offline/mock mode source missing. Since prompt says no real network detection, plan should use explicit mock/offline flag/copy only, likely derived from prototype config or preview param, not connectivity APIs.
- No-agent-selected applicability unclear. Existing ViewModel seeds default agents and `activeAgentId = "hermes"`; plan must decide if placeholder is preview-only/future-safe or if state supports `activeAgentId: String?` without broad ViewModel rewrite.
- Command suggestions missing detail. Need exact suggestion labels/actions and whether they are display-only or send prompt via callback.
- Must preserve existing chat shell modular structure and Hermes tokens. Avoid creating parallel duplicate empty component in `ui/states/*` while leaving `ui/chat/EmptyTimelinePlaceholder.kt` active.

Approve after plan names files, data types, callbacks, and preview coverage. No implementation yet.
