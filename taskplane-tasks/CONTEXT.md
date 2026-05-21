# Taskplane Context

## Discoveries

- [ ] **Android Gradle wrapper/scaffold missing** — `android-client-shell/` contains `build.gradle.kts`, but no `gradlew`; repo root also lacks wrapper/settings scaffold, so Compose compile verification is unavailable until scaffold is restored. (discovered during TP-001)
- [x] **Hermes theme tokens introduced** — Minimal-pro Compose foundation now lives in `ui/theme/HermesTokens.kt`, with restrained color, spacing, radius, border, surface, and motion tokens wired through `Color.kt`, `Theme.kt`, and `Type.kt`. (discovered during TP-001)
- [x] **Chat shell split introduced** — Chat screen preview now delegates to modular Compose pieces in `android-client-shell/src/main/java/com/universal/messenger/ui/chat/`: `ChatShell`, `ChatHeader`, `ChatTimeline`, `ChatBubble`, `ChatInputAnchor`, `EmptyTimelinePlaceholder`, and `ChatModels`. (discovered during TP-002)
- [x] **Agent picker UI components introduced** — Adaptive agent picker lives under `android-client-shell/src/main/java/com/universal/messenger/ui/agents/` with UI-only catalog metadata, compact chips, and bottom-sheet-ready profile selector. Room `AgentEntity` schema remains unchanged. (discovered during TP-003)
- [x] **SDUI renderer contract centralized** — Stable widget names and envelope live in `model/SduiModels.kt`; preview factories live in `ui/sdui/SduiMockPayloads.kt`; `ui/GenerativeUiRenderer.kt` unwraps `payload` and dispatches by `SduiWidgetType`, including unknown fallback. (discovered during TP-009)
- [x] **Streaming prototype contract introduced** — Streaming lifecycle lives in `model/StreamingModels.kt`; deterministic mock text source remains available via `network/StreamProcessor.mockAgentEvents()` while SSE stays default; visible cursor/progress UI lives under `ui/streaming/` and is consumed by chat timeline through `StreamingState`. (discovered during TP-004)
