# Plan Review: TP-002 Step 1

Verdict: **Approved to implement**

Revised Step 1 plan addresses R001 blockers.

## What works

- Component split now concrete: `ChatShell`, `ChatHeader`, `ChatTimeline`, `ChatBubble`, `ChatInputAnchor`, `EmptyTimelinePlaceholder`, mock model.
- Entrypoint preservation explicit: keep `ChatScreenPreview()` and default preview, delegate new shell/timeline pieces.
- Token usage explicit: TP-001 Hermes spacing/radius/surface/border/motion tokens required.
- Timeline path list-driven with user/assistant mock bubbles plus empty state.
- Scope guard clear: no backend, streaming, OCR, persistence, SDUI expansion.
- Verification fallback matches known context: Gradle wrapper/scaffold missing, document blocker if compile unavailable.

## Implementation notes

- Keep existing complex prototype behavior either untouched in `ChatScreenPreview.kt` or passed via slots. Do not delete agent selector, attachment mocks, thought/card mocks unless replacement preserves preview behavior.
- Prefer stable, small params for new components; avoid coupling shell to future ViewModel or network types.
- New `ui/chat/` components should import `HermesDarkTokens`/theme tokens, not add more raw spacing/radius constants except unavoidable one-offs.
- Add empty-state render path reachable from preview or local preview, so criteria can be visually checked.
- Update `STATUS.md` after implementation with compile blocker details; current `Blockers` section has stray table row from R001 and should be cleaned.

## Scope boundary

Step 1 should stop after shell/timeline foundation and mock rendering. Leave real input send, agent picker work, streaming, thoughts, files, cards, database, and backend for later tasks.
