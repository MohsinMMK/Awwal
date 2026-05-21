# Review R001 — Plan Step 1: Google mock card components

Verdict: **Changes requested**

Plan missing. STATUS has checklist only, no concrete Step 1 design. Task touches SDUI contract, existing renderer, new model package, and mock action semantics; need exact approach before implementation.

Required fixes before implementation:

1. Define Google card model shape
   - Add planned classes in `model/GoogleWorkspaceModels.kt` for Gmail item/list, Calendar event/conflict, approval/action card state.
   - State field names matching SDUI payloads. Existing renderer uses `emails`, `sender`, `avatar`, `avatarColor`, `subject`, `snippet`, `date`, `title`, `timeRange`, `location`, `action`.
   - Include conflict-specific fields, not only generic calendar hold.

2. Align with TP-009 SDUI contract
   - Use existing `SduiWidgetType` / `SduiWidgetEnvelope`; do not invent parallel type dispatch.
   - Name any new wire types needed for approval/action cards, or explain reuse of `card`/`button`/`calendar_event`.
   - Preserve raw JSON compatibility: top-level `type` with optional `payload`, current inline payload shape still renders.

3. Extract renderer safely
   - Existing `GenerativeUiRenderer.kt` already has inline `RenderGmailList` and `RenderCalendarEvent`.
   - Plan should say whether moving these into `ui/google/*` or wrapping them, and how imports/API stay small.
   - Avoid making `GenerativeUiRenderer.kt` larger; it should dispatch to Google composables.

4. Mock-only action boundary must be visible
   - Every Gmail/Calendar/approval action must emit simulated action IDs only.
   - UI must display clear fake confirmation text/state, e.g. “Simulated — no email sent / no calendar write.”
   - No OAuth, no Google API clients, no network/service dependencies.

5. Approval/action state needs caller-owned behavior
   - Plan should define composable inputs for pending/approved/declined/confirmed states.
   - Do not store fake action state globally inside renderer unless scoped and preview-safe.
   - `onActionClick(action, payload)` payload should include enough IDs/titles for host confirmation.

6. Verification plan missing
   - `android-client-shell` has no Gradle wrapper per `taskplane-tasks/CONTEXT.md`; plan must document build blocker or alternative available command.
   - Add targeted static checks: compile imports mentally insufficient; verify files package paths and references.
   - Step 2 still runs `./test.sh`; Step 1 plan should not ignore known Android build gap.

Approve after plan names concrete files/composables/models, exact wire types/fields, action simulation UX, and renderer integration strategy.
