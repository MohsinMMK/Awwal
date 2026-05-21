# R006 Code Review — Step 1 Integration pass

Verdict: REVISE

## Findings

### 1. Integrated attachment flow still not reachable
Severity: High

`ChatIntegrationRoute` accepts `attachments`, `onAttachClick`, `onRemoveAttachment`, and `onClearAttachments`, but all attachment mutation callbacks default to no-op and route never owns attachment state. Only reachable integrated entrypoint passes static `HermesMockAttachments` with no clear/remove/add handlers and `onIntent = {}`. So plus/remove/send flow cannot prove file/OCR integration; real caller must invent missing state outside route. This conflicts with Step 1 goal/status saying route owns ephemeral picker/attachment controls and local file/OCR mock path works coherently.

Locations:
- `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatIntegrationRoute.kt:100-138`
- `android-client-shell/src/main/java/com/universal/messenger/ui/ChatScreenPreview.kt:20-35`
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/ChatViewModel.kt:213-245`

Fix: make integrated route/demo own mock attachment state (`remember { mutableStateListOf(...) }` or caller-owned state with non-noop handlers wired in reachable preview/screen). Add attach cycles mock files, remove deletes one, send clears sent attachments, and send dispatch reaches `ChatIntent.SendMessage(prompt, sentAttachments)`.

## Notes

- Diff reviewed against `51ce2ffbdc1cd68e545a04bc86189ee46216457e`.
- Build not run; `android-client-shell` still lacks Gradle wrapper/settings scaffold (`gradlew-missing`, `settings-missing`).
