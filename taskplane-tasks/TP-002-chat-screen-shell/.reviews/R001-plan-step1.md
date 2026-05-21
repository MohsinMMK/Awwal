# Plan Review: TP-002 Step 1

Verdict: **Needs revision before implementation**

Reason: Step plan in `STATUS.md` only repeats prompt checklist. No concrete extraction map, component API, or verification fallback.

## Must fix plan

1. **Define component split**
   - Proposed files under `ui/chat/` missing.
   - Need name/responsibility list, e.g. `ChatScaffold`, `ChatHeader`, `ChatTimeline`, `ChatBubble`, `ChatInputAnchor`, `EmptyTimelinePlaceholder`.

2. **Preserve preview entrypoint**
   - `ChatScreenPreview.kt` currently owns agent selector, attachments, cognitive logs, SDUI card, scroll FAB, dialog.
   - Plan must say what stays in entrypoint vs moves. Avoid accidental removal of existing preview behavior unless task scope says placeholder only.

3. **Use TP-001 tokens**
   - Plan should call out `HermesTokens.kt` usage for spacing/radius/surfaces/borders/motion.
   - Avoid adding more raw `dp`, `RoundedCornerShape`, and legacy color constants in new components unless justified.

4. **Mock message model**
   - Need tiny local model or sealed type for user/assistant mock rows.
   - Timeline should render list data plus empty state path, not hardcoded independent `item {}` blocks.

5. **Verification blocker handling**
   - `taskplane-tasks/CONTEXT.md` already says Gradle wrapper/scaffold missing.
   - Plan should state targeted compile unavailable, document blocker in `STATUS.md`, and run any feasible static check only if available.

## Scope guard

Do not implement backend, streaming, OCR, real input behavior, agent persistence, or SDUI expansion. Step 1 should only modularize shell/timeline and keep placeholders.

## Recommended revised plan shape

- Inspect current `ChatScreenPreview.kt` and theme tokens.
- Create `ui/chat/` components with stable params and mock-only data.
- Keep `ChatScreenPreview()` as preview entrypoint wrapping new shell.
- Move reusable shell/timeline/bubble/input-anchor pieces; leave complex existing feature mocks intact or pass as slots.
- Add empty state preview path/component.
- Attempt Android build only if wrapper/scaffold exists; otherwise log known blocker.

