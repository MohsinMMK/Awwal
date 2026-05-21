# Review R002 — Plan Step 2: Testing & Verification

Verdict: **Changes requested**

Step 2 plan too thin. Checklist repeats prompt, but misses known repo constraint and targeted verification for new Google card code.

Required fixes before Step 2 execution:

1. Name exact commands and expected handling
   - Run root `./test.sh` for gateway/SSE smoke.
   - Try Android build from `android-client-shell`, but repo lacks `gradlew` and Android scaffold per `taskplane-tasks/CONTEXT.md`.
   - Plan must say: attempt `./gradlew assembleDebug`; if missing, document blocker with exact error and do not mark build passed.

2. Add static verification for touched Kotlin files
   - Confirm packages/imports resolve across:
     - `model/GoogleWorkspaceModels.kt`
     - `ui/google/GoogleWorkspaceCards.kt`
     - `ui/google/GoogleWorkspacePayloads.kt`
     - `ui/GenerativeUiRenderer.kt`
   - Check renderer dispatch uses existing `SduiWidgetType` / envelope path from TP-009, not parallel widget routing.

3. Verify mock-only boundary
   - Grep for forbidden Google/OAuth/API additions in Android changes.
   - Confirm actions show simulated/no-write confirmation copy.
   - Confirm no network/service dependency added for Gmail/Calendar cards.

4. Verify coverage of all acceptance criteria
   - Gmail card mock render path.
   - Calendar event/conflict mock render path.
   - Approval/action card pending/approved/declined/confirmed or equivalent simulated states.
   - Unknown/legacy SDUI fallback unaffected.

5. Document outcomes in STATUS
   - Add command results to Execution Log.
   - If Android build blocked by missing wrapper/scaffold, add Blocker or Discovery, not silent pass.
   - Keep Step 2 incomplete until failures fixed or blocker documented.

Approve after plan includes exact command sequence, known Gradle blocker handling, static Kotlin checks, mock-only grep checks, and STATUS update requirements.
