# Plan Review: TP-015 Step 1 — Integration pass

Verdict: **Needs revision before implementation**

## Major gaps

1. **No concrete integration plan present.** STATUS only repeats Step 1 checklist. Need file-by-file sequence, expected data flow, and acceptance checks before broad integration starts.

2. **ViewModel ↔ UI bridge not planned.** Current `ChatViewModel` emits `ChatMessage` domain models, but `ChatShell` consumes `ChatMessageUi` plus separate `flightPayload` / `fileOcrPayload` / `streamingState` inputs. Plan must specify adapter or unified UI state mapper, including card payload routing and streaming finalization.

3. **Duplicate model resolution too vague.** Known duplicates/parallel contracts exist: `ChatMessage` vs `ChatMessageUi`, agent DB entities vs agent picker models/catalog, SDUI envelope models vs raw `JsonObject` UI card path. Plan must list which model owns each concern and which compatibility shims remain.

4. **Local mock path risk.** Step requires mock path without backend. Plan must explicitly keep `MockStreamSource`/default stream behavior working, avoid mandatory gateway calls for send/action paths, and define fallback UX for action dispatch failures.

5. **State ownership unclear.** Attachments, thought display mode, selected agent, streaming lifecycle, offline/error/no-agent states need one owner each. Plan should say whether `ChatViewModel`, preview shell, or route-level composable owns them.

6. **Verification hooks missing from Step 1.** Even before Step 2 full tests, plan should include smoke checks: previews compile conceptually, no broken imports, no removed mock fixtures, gateway untouched unless envelope mismatch found.

## Required additions

- Add short implementation sequence:
  1. Inventory current contracts and duplicate models.
  2. Build mapper from `ChatUiState` to `ChatShell` props.
  3. Wire agent picker callbacks, input send/attachments, thought mode selector, streaming state, SDUI/file/OCR cards.
  4. Preserve preview fixtures and local mock stream defaults.
  5. Only modify gateway if Android/gateway SDUI envelope mismatch exists.

- Add explicit non-goals: no real OAuth/OCR/LLM, no hiding missing Gradle scaffold, no new backend requirement.

- Add acceptance checklist for Step 1: agent switch updates timeline, send renders user + streaming + final agent text, keyword card renders, attachment mock renders OCR thoughts/card, offline mock banner remains possible, no-agent state remains possible.

## Recommendation

Revise plan, then proceed. Scope good, but current plan lacks enough detail to prevent another parallel-slice mismatch.
