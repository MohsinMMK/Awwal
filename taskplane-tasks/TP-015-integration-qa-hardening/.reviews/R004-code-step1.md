# R004 Code Review — Step 1 Integration Pass

Verdict: REVISE

Findings:

1. **P1 — SDUI cards lose timeline order.**  
   `toChatShellState()` strips `ChatMessage.GenerativeUiCard` from message rows and sends cards separately; `ChatTimeline` renders all bubbles first, then all cards. Persisted stream order like `User → UI card → AgentText` becomes `User → AgentText → UI card`, so cards/actions no longer appear at point agent emitted them. This breaks coherent chat flow and Room timeline fidelity.  
   Locations: `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatIntegrationRoute.kt:54-76`, `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatTimeline.kt:82-109`  
   Fix: keep single ordered timeline item model covering bubbles + cards, or render cards inline while mapping `ChatMessage` list.

Notes:
- Diff reviewed against `51ce2ffbdc1cd68e545a04bc86189ee46216457e`.
- Build not run; `android-client-shell` still lacks Gradle wrapper/settings scaffold.
