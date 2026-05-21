# R001 Plan Review — Step 1: Agent picker components

## Verdict

Changes requested. Step checklist matches mission, but plan too vague for model/storage boundary and callback API.

## Must fix before implementation

1. Define UI model/source of truth.
   - Existing `AgentEntity` has no task tags.
   - If adding tags to `AgentEntity`, Room schema needs version bump + migration. Avoid unless needed.
   - Prefer UI-layer catalog/model under `ui/agents` for tags/capabilities, mapped by `agentId` to existing agents.

2. Reconcile mock catalog with existing defaults.
   - `ChatViewModel` already seeds Hermes, OpenClaw, Aether.
   - Plan must avoid second conflicting catalog names/descriptions.
   - Either reuse existing `AgentEntity` list and enrich with UI metadata, or clearly scope mock catalog to previews/demo only.

3. Specify stateless selection API.
   - Required shape: `agents`, `selectedAgentId`, `onAgentSelected(agentId)`.
   - Components should not own app selection state or call `ChatViewModel` directly.

4. Keep expanded selector bottom-sheet-ready.
   - Implement content composable independent from `ModalBottomSheet` state.
   - Caller controls sheet chrome/lifecycle later.

5. Add previews/compile hooks.
   - Use `UniversalMessengerTheme`.
   - Use existing Hermes tokens/colors. No new design system.

## Recommended file plan

- `ui/agents/AgentCatalog.kt` — mock/enrichment metadata with task tags.
- `ui/agents/AgentPickerModels.kt` — UI model if needed.
- `ui/agents/AgentCompactSelector.kt` — chip row.
- `ui/agents/AgentProfileSelector.kt` — expanded/profile-card content.
- Leave `model/AgentFrame.kt` unchanged unless concrete serialization need appears.
- Leave `db/AgentEntity.kt` unchanged unless migration included.

## Verification notes

- `taskplane-tasks/CONTEXT.md` says Android Gradle wrapper/scaffold missing. Step 2 must document this blocker if still true; do not claim `./gradlew assembleDebug` passed.
- `./test.sh` can still be attempted from repo root if available.

## Scope guardrails

- No backend agent work.
- No chat screen rewrite.
- No dependency additions unless justified.
- No Room schema change without migration.
