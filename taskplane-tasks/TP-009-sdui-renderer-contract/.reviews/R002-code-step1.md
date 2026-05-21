# R002 Code Review — Step 1

Verdict: REQUEST CHANGES

## Findings

### 1. Build breaks: dispatch calls missing composables
Severity: Blocker

`GenerativeUiRenderer.kt:52-53` routes `CalendarEvent` and `FileOcrCard` to `RenderCalendarEvent(...)` / `RenderFileOcrCard(...)`, but neither function exists in file/project. Kotlin compile fails with unresolved references.

Fix: add implementations, or remove enum dispatch until renderers exist and let unknown fallback handle them.

### 2. Contract envelope not honored by renderer or mocks
Severity: Major

`SduiWidgetEnvelope` defines `payload` at `SduiModels.kt:30-35`, but `GenerativeUiRenderer` dispatch/renderers read all fields from top-level `schema`, and `SduiMockPayloads` emit flat objects (`type`, `origin`, `emails`, etc.) instead of envelope-shaped objects. Any caller using new contract shape like `{ type, payload: { ... } }` renders defaults/blank content.

Fix: choose one stable contract. Prefer renderer unwraps `payload` for known widgets and mock factories emit `SduiWidgetEnvelope` JSON consistently, or remove envelope until supported.

## Checks

- Ran required `git diff --name-only`.
- Ran required diff/stat and inspected changed files.
- Attempted Android compile: `cd android-client-shell && ./gradlew compileDebugKotlin --console=plain` failed because `./gradlew` absent in `android-client-shell`.
