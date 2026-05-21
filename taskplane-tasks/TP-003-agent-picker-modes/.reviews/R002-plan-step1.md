# R002 Plan Review — Step 1: Agent picker components

## Verdict

APPROVE with guardrails. R001 gaps now addressed in STATUS: UI-only boundary, stateless API, no Room schema changes.

## Required during implementation

1. Keep catalog UI-only.
   - Do not add task tags to `AgentEntity`.
   - Do not bump Room schema for Step 1.
   - Prefer `ui/agents/AgentCatalog.kt` metadata keyed by existing IDs: `hermes`, `openclaw`, `aether`.

2. Reuse existing agent identity.
   - Match `ChatViewModel` seeded names/descriptions unless deliberately enriched in UI model.
   - Avoid conflicting duplicate source of truth for persistence.

3. Components stay stateless.
   - API shape: `agents`, `selectedAgentId`, `onAgentSelected(agentId)`.
   - No direct `ChatViewModel` dependency.
   - No local app selection ownership beyond preview/demo state.

4. Expanded selector stays bottom-sheet-ready.
   - Content composable only.
   - Caller owns `ModalBottomSheet` state/chrome later.

5. Use existing design system.
   - Use `UniversalMessengerTheme`, `MaterialTheme`, `HermesTokens`/existing colors.
   - No new theme layer or dependency.

6. Add previews where possible.
   - Compact chip selector preview.
   - Profile-card selector preview.
   - Preview data from same mock catalog.

## Suggested file shape

- `ui/agents/AgentPickerModels.kt`
- `ui/agents/AgentCatalog.kt`
- `ui/agents/AgentCompactSelector.kt`
- `ui/agents/AgentProfileSelector.kt`

Leave unchanged unless hard need appears:

- `model/AgentFrame.kt`
- `db/AgentEntity.kt`

## Notes

`taskplane-tasks/CONTEXT.md` still says Android Gradle wrapper/scaffold missing. Step 2 must document build blocker if still true. Also STATUS has execution-log row under Blockers area; clean before delivery.
