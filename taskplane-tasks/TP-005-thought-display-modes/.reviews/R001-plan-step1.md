# Review: Step 1 Plan — Thought mode model and UI

Verdict: **Needs revision before implementation**

Reason: STATUS has checklist only, not concrete Step 1 plan. Enough requirements exist in PROMPT, but plan lacks key decisions needed to avoid wrong UI/state shape.

## Must clarify

1. **Mode semantics**
   - Define exact behavior for four modes:
     - `Hidden`: render no thought/activity section.
     - `CollapsedLogs`: compact latest activity/count only; details hidden unless expanded.
     - `LivePipeline`: current live pipeline card, focused on running/latest activity.
     - `FullTimeline`: render all mock activity logs chronologically.
   - Without this, implementer may duplicate current expandable pipeline and call it done.

2. **State ownership**
   - Selector state should be hoisted, not buried only inside `CognitivePipeline`.
   - Plan should thread `ThoughtDisplayMode` through `ChatShell` → `ChatTimeline` → `CognitivePipeline` or add `ChatUiState.thoughtDisplayMode` + `ChatIntent.SetThoughtDisplayMode`.
   - Preview-only local state insufficient for user-selectable product behavior.

3. **Mock-only wording boundary**
   - UI labels must use “Activity”, “Pipeline”, “Logs”, “Details”.
   - Avoid “chain-of-thought”, “reasoning”, “inner thought”. Existing `thought` field can remain DTO/storage field, but displayed label should not expose it as reasoning.

4. **Room scope**
   - Plan mentions `ThoughtEntity.kt`, but Step 1 likely does not need schema change.
   - If storing selected mode in DB, plan must include Room version/migration. Safer: no `ThoughtEntity` change for Step 1.

5. **New file structure**
   - Specify `model/ThoughtDisplayMode.kt` enum with display label/description or extension helpers.
   - Specify `ui/thoughts/ThoughtModeSelector.kt` and possible renderer helpers.
   - Keep `CognitivePipeline.kt` as renderer adapter, not monolith with selector + state + rendering all mixed.

## Acceptable implementation shape

- Add `ThoughtDisplayMode` enum: `Hidden`, `CollapsedLogs`, `LivePipeline`, `FullTimeline`.
- Add selector composable under `ui/thoughts/`, caller-owned `selectedMode`, `onModeSelected`.
- Add mode param to timeline/pipeline rendering.
- Hide whole section for `Hidden`, including “COGNITIVE PIPELINE LOGS” header.
- Keep current mock payloads only; no backend dependency.
- No Room schema change unless separate migration plan added.

## Review result

Revise Step 1 plan with above decisions, then implement. Current checklist too vague for reliable review.
