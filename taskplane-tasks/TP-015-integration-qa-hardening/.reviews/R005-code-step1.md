# R005 Code Review — Step 1 Integration pass

Verdict: REVISE

## Findings

### 1. Duplicate LazyColumn keys for repeated SDUI card ids crash timeline
Severity: High

`ChatUiState.toChatShellState()` builds SDUI item id as `sdui-${message.cardId.ifBlank { index.toString() }}`. OCR sends always persist `cardId = "mock_receipt_ocr"`; repeated attachment sends produce multiple `ChatMessage.GenerativeUiCard` entries with same id. `LazyColumn.items(key = { it.id })` then gets duplicate keys and Compose throws duplicate-key runtime error.

Location: `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatIntegrationRoute.kt:71-72`

Fix: include stable per-row discriminator, e.g. index/timestamp/entity id, even when `cardId` present: `sdui-$index-${message.cardId}`. Longer term carry DB message id into domain model.

### 2. Agent switch leaks prior agent active card/thought state into new agent
Severity: Medium

`switchAgent()` only changes `activeAgentId`, then async observes new messages/thoughts. It does not clear `activeGenerativeUi`, `activeThoughts`, `messages`, or error. `toChatShellState()` appends `activeGenerativeUi` when not already present, so previous agent card can show under newly selected agent until next DB emission or send.

Locations:
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/ChatViewModel.kt:125-128`
- `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatIntegrationRoute.kt:77-80`

Fix: on switch, clear transient run/card/thought/error state immediately before observing new agent. If no DAO, maintain per-agent mock histories or clear messages to avoid cross-agent timeline bleed.

## Notes

No build run in review. Diff inspected only.
