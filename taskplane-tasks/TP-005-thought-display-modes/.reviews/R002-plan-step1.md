# Review: Step 1 Plan — Thought mode model and UI

Verdict: **Approved for implementation**

Reason: Revised STATUS now captures key decisions missing in R001: explicit four-mode semantics, caller-owned selector, safe labels, no Room schema change, chat-shell threading, hidden/full timeline behavior.

## Plan strengths

- `ThoughtDisplayMode` scope clear: Hidden, Collapsed Logs, Live Pipeline, Full Timeline.
- Selector ownership clear: caller-owned, under `ui/thoughts/`, not buried in `CognitivePipeline`.
- State path clear enough: thread through `ChatShell` / `ChatTimeline` / `CognitivePipeline`; avoids preview-only dead end.
- Room risk handled: “without Room schema changes” avoids migration for UI-only mode.
- Safety boundary explicit: use Activity/Pipeline/Logs labels, avoid chain-of-thought wording.

## Implementation guardrails

1. `Hidden` must remove entire thought section, including `COGNITIVE PIPELINE LOGS` header.
2. `CollapsedLogs` should render compact latest activity + count/status, with details not shown unless user expands.
3. `LivePipeline` can adapt current `CognitivePipeline`, focused on latest/running state.
4. `FullTimeline` should render all mock activity logs in chronological order, not only latest card.
5. Do not add selected mode to `ThoughtEntity` in Step 1. If persistence requested later, add migration plan.
6. Avoid UI strings: “chain-of-thought”, “reasoning”, “inner thought”. Existing field name `thought` may remain internal.

## Minor note

Current `CognitivePipeline` uses local `isExpanded`. Fine for card expansion, but mode selection state must remain hoisted. Keep those separate.

## Review result

Proceed with Step 1 implementation.
