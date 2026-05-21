# Plan Review — TP-004 Step 1: Streaming state and UI hooks

Verdict: **REVISE**

Plan missing. STATUS only has checklist, no implementation design. Step touches ViewModel, stream abstraction, UI contract, and Room-backed timeline. Need concrete plan before code.

## Required plan details

1. **Streaming model contract**
   - Define `StreamingModels.kt` types: `Idle`, `Loading`, `Streaming(text, cursorVisible/progress)`, `Done`, `Error(message)`, maybe `Cancelled`.
   - Clarify relation to existing `ChatUiState.streamingText`, `isLoading`, `error`. Avoid parallel sources of truth.

2. **Mock stream source**
   - Must not depend on backend. Current `StreamProcessor.streamAgentEvents()` always opens SSE at `10.0.2.2`.
   - Add injectable/mock incremental source or fallback method with deterministic chunks + delays.
   - Keep interface future-SSE compatible, likely `Flow<AgentFrame>` or separate `Flow<StreamingDelta>`.

3. **ViewModel lifecycle/cancel/error**
   - Track active streaming `Job`; cancel previous stream on new send or explicit cancel.
   - Add `CancelStreaming` intent or justify defer despite prompt requiring cancel hook.
   - Use `try/catch/finally` and handle `CancellationException` correctly; do not convert normal cancel into network error.
   - Snapshot `activeAgentId` per run; decide behavior if user switches agents while stream active.

4. **Persistence semantics**
   - Current code appends `streamingText` during stream, then inserts final `AGENT` message into Room. Plan must avoid duplicate/invisible states when Room collector refreshes `messages` while streaming.
   - Define whether partial assistant text is persisted or only final text. Completion criteria only require mock streaming state/API; final persistence still should match existing behavior.

5. **UI hook placement**
   - Chat UI is modular under `ui/chat/*`; plan should wire streaming display through `ChatShell`/`ChatTimeline`, not only preview code.
   - Add `ui/streaming/*` composable cursor/progress, then render as assistant pending bubble or timeline footer.
   - Plan should include stable keys so LazyColumn does not jump/recompose oddly.

6. **Send path**
   - Current `ChatInputAnchor` has no text state passed to `onSendClick`; preview/manual prototype may not send real typed prompt. Plan must say how prompt reaches `ChatIntent.SendMessage` for manual use, or document scope limited to ViewModel API preview.

7. **Compatibility with existing frame models**
   - Existing `AgentFrame.kt` already has text/thought/ui/action payloads. Plan should avoid duplicate model names or conflicting serializers.
   - If adding `StreamingModels.kt`, make it state/UI-specific, not replacement for frame protocol.

8. **Verification**
   - Context says Android Gradle wrapper missing. Plan should include available verification and blocker note for `./gradlew assembleDebug` if still absent.
   - Step 2 says run `./test.sh`; plan should not claim full Android build unless scaffold exists.

## Suggested shape

- `StreamingModels.kt`: sealed `StreamingState`, `StreamingEvent`/`StreamingSource` if useful.
- `StreamProcessor`: add deterministic `mockAgentEvents(prompt): Flow<AgentFrame>` or constructor-injected source; keep SSE method intact.
- `ChatViewModel`: replace `streamingText/isLoading/error` triad or map them from one `streamingState`; add active job + cancel intent.
- `ui/streaming/StreamingCursor.kt`: small composable used by timeline pending assistant bubble.
- `ChatTimeline`: accept `streamingState` or pending text and render footer assistant bubble.

## Blocker

No actual step plan supplied in task files. Approve only after plan states concrete file-level changes and above edge cases.
