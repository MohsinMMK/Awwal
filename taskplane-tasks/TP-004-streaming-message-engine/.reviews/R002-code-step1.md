# Code Review — TP-004 Step 1: Streaming state and UI hooks

Verdict: **REVISE**

## Findings

1. **High — Cancellation corrupts stream state and can flush wrong text**  
   `ChatViewModel.kt:151-316` cancels previous `streamingJob`, but cancelled coroutine catches `CancellationException` via `catch (e: Exception)` at `268`, then continues to final flush at `279`. Old job can set network error, overwrite new stream state, or insert `_uiState.value.streamingText` from newer run under old `currentAgentId`. Explicit cancel also races: `cancelStreaming()` clears text, then cancelled coroutine can overwrite `Done(partial)` with `Done("")` or error. Fix: catch/rethrow `CancellationException`, use run-local buffer, guard finalization to active job/run id, and skip flush on cancel unless intended.

2. **High — Error state immediately overwritten by Done**  
   `ChatViewModel.kt:268-299` sets `StreamingState.Error`, then code always executes final flush and sets `StreamingState.Done(finalStreamingText)`. UI never reliably sees error; failed SSE with partial text gets persisted as successful assistant message. Fix: return after error, or separate `try/catch/else/finally` so success-only flush happens only after normal completion.

3. **High — Streaming UI not wired to real state path**  
   `ChatShell.kt:15-58` and `ChatTimeline.kt:20-75` accept only `messages`; no `streamingState`/pending assistant item. `ChatScreenPreview.kt` adds static `isStreaming = true` mock message, but `ChatViewModel.streamingState` is not mapped into chat UI. Prototype manual use cannot show incremental state unless caller manually appends synthetic message. Fix: pass `StreamingState` into `ChatShell`/`ChatTimeline` or append derived pending `ChatMessageUi` with stable key from state.

4. **Medium — `StreamProcessor` default disables real SSE everywhere**  
   `StreamProcessor.kt:21-31` defaults `useMockStream = true`, so existing `streamAgentEvents()` no longer connects to gateway unless every construction site opts out. Step needs mock source usable without backend, not silent behavior change for production path. Fix: inject mode from caller/build config, or expose `mockAgentEvents()` while preserving existing SSE default.

## Notes

- Did not run Android build. `android-client-shell/` has no Gradle wrapper in worktree.
- Diff/read completed against baseline `4e591108e9ae825a171c22bf576cfce80454271f`.
