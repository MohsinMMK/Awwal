# Taskplane Context

## Discoveries

- [ ] **Android Gradle wrapper/scaffold missing** — `android-client-shell/` contains `build.gradle.kts`, but no `gradlew`; repo root also lacks wrapper/settings scaffold, so Compose compile verification is unavailable until scaffold is restored. (discovered during TP-001)
- [x] **Hermes theme tokens introduced** — Minimal-pro Compose foundation now lives in `ui/theme/HermesTokens.kt`, with restrained color, spacing, radius, border, surface, and motion tokens wired through `Color.kt`, `Theme.kt`, and `Type.kt`. (discovered during TP-001)
- [x] **Chat shell split introduced** — Chat screen preview now delegates to modular Compose pieces in `android-client-shell/src/main/java/com/universal/messenger/ui/chat/`: `ChatShell`, `ChatHeader`, `ChatTimeline`, `ChatBubble`, `ChatInputAnchor`, `EmptyTimelinePlaceholder`, and `ChatModels`. (discovered during TP-002)
- [x] **Agent picker UI components introduced** — Adaptive agent picker lives under `android-client-shell/src/main/java/com/universal/messenger/ui/agents/` with UI-only catalog metadata, compact chips, and bottom-sheet-ready profile selector. Room `AgentEntity` schema remains unchanged. (discovered during TP-003)
- [x] **SDUI renderer contract centralized** — Stable widget names and envelope live in `model/SduiModels.kt`; preview factories live in `ui/sdui/SduiMockPayloads.kt`; `ui/GenerativeUiRenderer.kt` unwraps `payload` and dispatches by `SduiWidgetType`, including unknown fallback. (discovered during TP-009)
- [x] **Thought display modes introduced** — User-selectable mock activity visibility lives in `model/ThoughtDisplayMode.kt`, `ui/thoughts/ThoughtModeSelector.kt`, and `ui/CognitivePipeline.kt`; selection state is caller-owned and threaded through chat state/shell without Room schema changes. (discovered during TP-005)
