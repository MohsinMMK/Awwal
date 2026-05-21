# Plan Review: TP-012 Step 1

Verdict: REQUEST CHANGES

## Findings

1. Missing concrete Step 1 plan. `STATUS.md` only repeats checklist; no files/functions, approach, state ownership, or acceptance details. Cannot validate implementation risk.

2. Entry animation scope unclear. Current `AnimatedTimelineItem` lives in `ChatScreenPreview.kt` only, so production `ChatShell` previews without injected `timelineItem` get no motion. Plan must move/reuse motion helper under `ui/motion/*` and wire through chat surface intentionally.

3. Scroll-to-bottom behavior unspecified. Need define `LazyListState` conditions: when auto-scroll on new/streaming item, when suppress because user scrolled away, and when show return affordance. Avoid stealing scroll during reading.

4. Header scroll treatment unspecified. `ChatHeader` has no scroll-state input. Plan must add derived scroll state from `LazyListState` and pass compact/scrolled flag or progress into header, with restrained alpha/border change.

5. Accessibility/reduced-motion handling missing. Plan says restrained, but no mechanism. Need keep durations token-based, small offsets, no infinite item motion, stable keys, and avoid re-trigger on recomposition/stream chunks.

6. Verification gap. Prompt requires `./test.sh` and Android build or documented blocker. Context says Gradle wrapper missing; plan should mention expected blocker and still run feasible checks.

## Required Plan Updates

- List target files and new `ui/motion` helpers.
- Specify entry transition API and how previews/chat calls consume it.
- Specify auto-scroll + FAB visibility rules using `LazyListState`.
- Specify header scrolled-state API.
- Specify accessibility constraints and no flashy effects.
- Specify verification commands/blocker handling.
