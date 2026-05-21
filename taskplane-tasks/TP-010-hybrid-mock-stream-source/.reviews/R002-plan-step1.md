# Plan Review: Step 1 — Hybrid stream source

Verdict: **Approved with notes**

## What improved

- `StreamSource` contract now explicit: `stream(prompt): Flow<AgentFrame>`.
- Default local mode preserves backend-optional prototype.
- `MockStreamSource` planned as deterministic source, not boolean branch inside `StreamProcessor`.
- Local mock covers required frame classes: text, thought, UI widget.
- Gateway fallback behavior specified: connection/decode failure routes to mock unless strict mode requested.
- Gateway change policy sane: modify `server.js` only if envelope/payload mismatch exists.
- Step 2 verification named: full `./test.sh` plus Android build/blocker.

## Notes for implementation

1. **Define mode API concretely.**
   Use enum/sealed config, e.g. `StreamMode.LocalMock`, `Gateway(fallbackToMock = true)`, `GatewayStrict`. Avoid resurrecting `useMockStream: Boolean`.

2. **Keep fallback observable but non-fatal.**
   Log gateway failure. Consider emitting `THOUGHT_FRAME` with `state = "FAILED"` before mock fallback so UI explains degradation. Strict mode may throw.

3. **Do not hide decode contract regressions silently.**
   Per-frame parse failure fallback can mask bad server changes. For non-strict mode, log raw event/type and then fallback. For strict mode, throw. Targeted decode check should catch sample gateway frames.

4. **Use TP-009 SDUI envelope exactly.**
   `UI_FRAME.payload` should be `UiFramePayload(cardId, schema)`. `schema` should contain SDUI widget envelope (`type`, `version`, `payload`) matching `SduiMockPayloads`/renderer expectations.

5. **Make mock deterministic enough for checks.**
   Avoid `System.currentTimeMillis()` if tests assert equality. Prefer fixed or monotonic fixture timestamps in `MockStreamSource`, or test only ordered types/payloads.

6. **Scope server edits tightly.**
   Current gateway already emits `type`, ISO `timestamp`, `payload`; likely compatible. Only adjust widget schema if TP-009 renderer needs new envelope shape.

## Verdict detail

Plan now satisfies Step 1 requirements. Implement with concrete source config, deterministic mock fixtures, clear fallback semantics, and contract-focused checks.
