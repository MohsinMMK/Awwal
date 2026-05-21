# Plan Review: Step 1 — Hybrid stream source

Verdict: **Needs changes**

## Findings

1. **No concrete Step 1 plan present.**
   `STATUS.md` lists checklist only. No design for abstraction, source selection, fallback flow, or files/classes. Cannot validate approach against task criteria.

2. **Abstraction boundary unspecified.**
   Current `StreamProcessor` owns both SSE and mock token stream behind `useMockStream`. Plan must define interface/class split, likely `MockStreamSource.kt`, and keep `StreamProcessor` as consumer/orchestrator or gateway source. Avoid adding more boolean branching.

3. **Local mock not aligned with requirement.**
   Existing mock emits only `TEXT_FRAME`. Step requires deterministic `text/thought/widget` frames. Plan must name scenarios and exact frame sequence for generic, itinerary, email/receipt, budget/expense prompts.

4. **Fallback behavior undefined.**
   Current SSE path catches `IOException` then rethrows. Requirement says unavailable gateway degrades cleanly. Plan must state gateway failure emits local mock frames or error frame then local fallback, without crashing UI collection.

5. **Gateway contract check missing.**
   Gateway already emits `TEXT_FRAME`, `THOUGHT_FRAME`, `UI_FRAME` envelope matching `AgentFrame`. Plan should verify payload keys against `TextFramePayload`, `ThoughtFramePayload`, `UiFramePayload`, and TP-009 SDUI schema envelope before changing `server.js`.

6. **Config/source selection not specified.**
   Need clear mode: local mock default for prototype, gateway optional via constructor/config/build flag. Must preserve backend not required.

7. **Testing plan too thin for Step 1.**
   Add targeted verification: local mode deterministic sequence, gateway-unavailable fallback, decode sample gateway frames, existing `./test.sh`/Android build in Step 2.

## Required plan updates before implementation

- Define `StreamSource` contract: `fun stream(prompt: String): Flow<AgentFrame>`.
- Add `MockStreamSource` with deterministic frame fixtures, including thought + UI frames using existing SDUI widget names.
- Define gateway source/fallback policy: on connection/decode failure, switch to `MockStreamSource` and emit no uncaught exception unless caller requested strict gateway.
- State default mode and how caller selects gateway.
- Confirm `server.js` modification only if contract mismatch found; otherwise leave unchanged.
- Add tests/manual checks for local mock and gateway fallback.
