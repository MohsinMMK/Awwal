# R003 Code Review — Step 1

Verdict: REQUEST CHANGES

## Findings

### 1. Raw backend buttons with action payload now render blank
Severity: Blocker

`toSduiDispatch()` treats any top-level `payload` object as SDUI envelope payload (`GenerativeUiRenderer.kt:65-68`). Existing gateway raw button schema uses `payload` for action params beside `label` and `action` (`server.js:1159-1163`, `1475-1478`). Dispatch now passes only `{ flightId, airline, price }` into `RenderButton`, so `label` and `action` become empty (`GenerativeUiRenderer.kt:238-240`). Flight selection/OAuth/calendar buttons lose visible text and click action.

Fix: distinguish envelope payload from legacy action payload. Example: unwrap only when schema is envelope-shaped (`version`/`metadata`/known envelope marker) or add type-specific compatibility: for `button`, keep raw schema unless payload object contains `label`/`action` as envelope content. Preserve existing gateway raw widgets.

### 2. Calendar action contract payload ignored
Severity: Major

`SduiAction` includes `payload` (`SduiModels.kt:39-43`), but `RenderCalendarEvent` ignores `action.payload` and always emits `mapOf("title" to title, "timeRange" to timeRange)` (`GenerativeUiRenderer.kt:841-879`). Any server/mock calendar action carrying event id, URL, calendar id, etc. cannot reach handler.

Fix: parse `action.payload` like `RenderButton` and merge only safe defaults if needed.

### 3. STATUS markdown corrupted/inaccurate
Severity: Minor

`STATUS.md` says R001 verdict `APPROVE` while `R001-plan-step1.md` verdict says changes requested, and review log rows are appended under Blockers after `*None*` (`STATUS.md:54`, `79-81`). Status no longer reliable for task tracking.

Fix: correct verdicts and move review events into Execution Log table.

## Checks

- Ran required `git diff --name-only`.
- Ran required full `git diff d142c6581416a201ca731dc7072cbe7837b0abc0..HEAD`.
- Read changed source/status files and prior R002 review.
- Did not run Android build: no `gradlew` found in repo/android-client-shell.
