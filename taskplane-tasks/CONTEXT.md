# Taskplane Context

## Discoveries

- [ ] **Android Gradle wrapper/scaffold missing** — `android-client-shell/` contains `build.gradle.kts`, but no `gradlew`; repo root also lacks wrapper/settings scaffold, so Compose compile verification is unavailable until scaffold is restored. (discovered during TP-001)
- [x] **Hermes theme tokens introduced** — Minimal-pro Compose foundation now lives in `ui/theme/HermesTokens.kt`, with restrained color, spacing, radius, border, surface, and motion tokens wired through `Color.kt`, `Theme.kt`, and `Type.kt`. (discovered during TP-001)
