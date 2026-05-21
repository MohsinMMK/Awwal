# R003 Code Review — Step 1 Integration Pass

Verdict: REVISE

Findings:

1. **P1 — `ChatIntegrationRoute` not wired into any entrypoint.**  
   `ChatIntegrationRoute` added, but repo references only declaration. Existing previews still call `HermesPreviewChatShell`, and no Activity/app route uses new adapter. Step goal says agent picker + input + streaming + thoughts + SDUI + OCR wired into coherent chat flow; current change builds bridge but never crosses it.  
   Location: `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatIntegrationRoute.kt:89`  
   Fix: replace actual chat entry/preview demo path with `ChatIntegrationRoute(uiState, onIntent, ...)`, or add reachable integrated preview/screen using `ChatViewModel` state.

2. **P2 — sent attachments remain attached after send, causing repeat OCR on later messages.**  
   `HermesInputBar.submit()` clears text/command only. `ChatIntegrationRoute` forwards `sentAttachments` to `SendMessage`, but has no clear-after-send path. If caller keeps attachment state, every later send still has same attachments and `ChatViewModel.startAgentTask()` emits OCR thoughts/card again.  
   Locations: `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatIntegrationRoute.kt:128`, `android-client-shell/src/main/java/com/universal/messenger/viewmodel/ChatViewModel.kt:202`  
   Fix: add clear callback or make route own attachment state and clear it after successful send.

Notes:
- Diff reviewed against `51ce2ffbdc1cd68e545a04bc86189ee46216457e`.
- Build not run; no Gradle wrapper/settings present in `android-client-shell`.
