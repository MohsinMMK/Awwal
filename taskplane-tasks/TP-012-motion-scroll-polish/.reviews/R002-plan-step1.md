# Plan Review: TP-012 Step 1

Verdict: APPROVED

## Assessment

Plan now addresses R001 gaps. Target helpers, chat wiring, scroll/FAB rules, header scroll state, restrained motion constraints, and verification commands/blocker handling all present.

## Notes For Implementation

1. Use real bottom index from `LazyListState.layoutInfo.totalItemsCount - 1`, not `messages.lastIndex`. Timeline has banners, error cards, SDUI, thought selector, pipeline.

2. Auto-scroll trigger should key off structural changes: message count/id changes, streaming item first appears/completes, or user send. Do not key off streaming text chunks; would steal scroll and re-run motion.

3. `showReturnToBottom` should account for partially visible last item. Prefer `derivedStateOf` from visible item info and total count, not only `firstVisibleItemIndex`.

4. Entry wrapper must preserve stable lazy keys and avoid repeated visibility reset on recomposition. Current `LaunchedEffect(Unit)` pattern OK if item identity stable.

5. Header treatment stay minimal: alpha/border/elevation only. No layout height jump unless planned/tested.

## Verification Expected

- Run `./test.sh`.
- Attempt Android build via available Gradle command; document known missing wrapper/scaffold blocker from `taskplane-tasks/CONTEXT.md` if still present.
