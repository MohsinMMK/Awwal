# Review R001 — Plan Step 1: SDUI contract and dispatch

Verdict: **Changes requested**

Plan too thin. STATUS has checklist only, no implementation plan. Step touches public SDUI contract and renderer dispatch; need exact model shape, compatibility path, and migration boundaries before code.

Required fixes before implementation:

1. Define contract explicitly
   - `SduiWidgetEnvelope` fields: stable `type`, optional `id`, optional `version`, payload/content shape.
   - Stable widget type constants/enum for existing names: `card`, `text`, `row`, `column`, `button`, `flight_option`, `status_banner`, `integration_badge`, `map_itinerary`, `gmail_list`, `expense_chart`.
   - Extension slots for future Gmail, Calendar, Files/OCR, itinerary, expense cards.

2. Preserve backend compatibility
   - Existing gateway sends raw JSON with top-level `schema.type` and widget fields beside `type`.
   - Plan must say typed models either parse current raw schema directly or provide adapter. No backend schema negotiation in task.

3. Separate model from rendering
   - New `model/SduiModels.kt` should own serializable models/type names/mock factories or factories placed in `ui/sdui` with clear package role.
   - `GenerativeUiRenderer.kt` should route through small dispatch surface, not grow another giant `when` plus inline parsing.

4. Unknown fallback details missing
   - Fallback must render visible, non-crashing card with unknown type label.
   - Missing/invalid `type` should use same fallback.
   - Nested unknown child should not blank whole parent.

5. Mock payload factories underspecified
   - Need factories for all current prototype cards: route map, Gmail list, expense chart, plus generic card/action examples from server.
   - Factories should use same stable type names as dispatch.

6. Verification plan missing for Step 1
   - At minimum compile path acknowledged: `android-client-shell` lacks Gradle wrapper per CONTEXT, so plan must use available build command or document blocker.
   - Add lightweight preview/manual check target if full build blocked.

Approve after plan names concrete files/classes/functions and states raw JSON compatibility strategy.
