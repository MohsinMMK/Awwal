# Task: TP-004 - Streaming Message Engine

**Created:** 2026-05-21
**Size:** M

## Review Level: 2 (Plan and Code)

**Assessment:** Streaming state touches ViewModel/network/model behavior. No security, but correctness impacts core UX.
**Score:** 4/8 — Blast radius: 1, Pattern novelty: 1, Security: 0, Reversibility: 2

## Mission

Make Hermes feel fast by adding deterministic mock streaming message state: incremental assistant text, streaming cursor/indicator, cancel/error hooks, and interface compatible with future SSE source.

## Dependencies

- **Task:** TP-002 (Chat shell must exist)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — streaming intent

## Environment

- **Workspace:** `android-client-shell/`
- **Services required:** None

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/ChatViewModel.kt`
- `android-client-shell/src/main/java/com/universal/messenger/network/StreamProcessor.kt`
- `android-client-shell/src/main/java/com/universal/messenger/model/StreamingModels.kt`
- `android-client-shell/src/main/java/com/universal/messenger/ui/streaming/*`

## Steps

### Step 0: Preflight

- [ ] Current ViewModel/StreamProcessor read
- [ ] TP-002 chat shell available or blocker documented

### Step 1: Streaming state and UI hooks

- [ ] Add streaming state model for idle/loading/streaming/done/error
- [ ] Add mock incremental stream source usable without backend
- [ ] Add composable cursor/progress indicator for assistant message
- [ ] Wire send action path enough for prototype preview/manual use

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/viewmodel/ChatViewModel.kt` (modified)
- `android-client-shell/src/main/java/com/universal/messenger/model/StreamingModels.kt` (new)
- `android-client-shell/src/main/java/com/universal/messenger/ui/streaming/*` (new)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if stream architecture changes
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — note streaming model path if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Mock streaming assistant response works through state/API
- [ ] UI has visible fast-streaming feedback
- [ ] Verification completed

## Git Commit Convention

Use TP-004 prefix in all commits.

## Do NOT

- Depend on live backend to show streaming
- Add real LLM calls
- Skip verification

---

## Amendments (Added During Execution)
