# Code Review — TP-004 Step 1: Streaming state and UI hooks

Verdict: **REVISE**

## Findings

1. **High — Agent switch leaves old stream visible in new agent timeline**  
   `ChatViewModel.kt:119-125,153-157,203-214` switches `activeAgentId` and Room collectors, but does not cancel/clear active `streamingJob` or `streamingState`. Old stream continues updating global streaming state after user switches agents, so new agent timeline can show previous agent's pending assistant bubble. Final message persists to old `currentAgentId`, but UI feedback during stream belongs to wrong selected agent. Fix: cancel streaming on agent switch or key streaming state by agent/run and only render when `activeAgentId == runAgentId`.

2. **High — Send path still cannot send typed prompt from chat UI**  
   `ChatInputAnchor.kt:26-74` exposes only `onSendClick: () -> Unit` and displays static placeholder text; no input state or prompt callback exists. `ChatShell` passes same zero-arg callback, and `ChatScreenPreview.kt` only hard-codes `StreamingState.Streaming(...)`. Step requires send path wired enough for prototype/manual use, but user cannot enter text or dispatch `ChatIntent.SendMessage(prompt)` through UI. Fix: add text state/input callback (`onSendClick(prompt)`), wire preview/manual screen to call ViewModel or mock state transition.

3. **Medium — Cancel with partial text drops assistant response from visible timeline**  
   `ChatViewModel.kt:336-346` sets `StreamingState.Done(partialText)` and clears `streamingText`, but does not insert/append partial assistant message. `ChatTimeline.kt:34-43` renders streaming bubble only for `isActive()`, so `Done(partialText)` is hidden unless some other caller reads it. Explicit cancel after tokens arrive makes visible partial response disappear. Fix: define cancel semantics: either persist/append partial text, add `Cancelled(partial)` rendered by timeline, or discard and set `Idle` intentionally.

## Notes

- R002 cancellation/error finalization issues mostly fixed: run-local buffer, `CancellationException` rethrow, error return, SSE default preserved.
- Android build not run. `android-client-shell/` has `build.gradle.kts` but no `gradlew` wrapper in worktree.
