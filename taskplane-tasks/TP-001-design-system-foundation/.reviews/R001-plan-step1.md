# R001 Plan Review — Step 1: Define minimal-pro tokens

Verdict: ✅ Approved with guardrails

## Findings

- Scope matches prompt. Theme-only files: `Color.kt`, `Theme.kt`, `Type.kt`, new `HermesTokens.kt`.
- Existing API uses `UniversalMessengerTheme`, `Typography`, and color aliases (`SlateBackground`, `AccentHighlight`, etc.). Plan must preserve these names or update all call sites.
- Current `darkTheme` parameter ignored. Step says light/dark defaults “if current theme allows”; current theme allows via separate schemes. Implement or document intentional dark-only behavior.
- Minimal-pro direction needs explicit token shape. Recommend stable buckets:
  - colors/surfaces/borders in `Color.kt`
  - spacing/radius/elevation/motion in `HermesTokens.kt`
  - Material schemes and preview-safe defaults in `Theme.kt`
  - restrained type scale adjustments in `Type.kt` only if needed
- Avoid cyber/luxury drift. Current comments say “premium”; tokens should stay neutral slate, low-chroma accent, no glow-heavy naming.

## Required before Step 1 complete

- Add `HermesTokens.kt` with Compose-safe token objects/classes using `dp` and duration ints/ms.
- Keep backward-compatible color aliases unless full repo compile proves no usage.
- Wire `darkTheme` correctly or note dark-only choice in `STATUS.md`.
- Run targeted Android compile/check if wrapper exists; otherwise document blocker in `STATUS.md`.

## Risk

Low. Main risk API churn from renaming existing theme symbols.
