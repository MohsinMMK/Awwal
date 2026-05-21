# Task: TP-010 - Hybrid Mock Stream Source

**Created:** 2026-05-21
**Size:** M

## Review Level: 2 (Plan and Code)

**Assessment:** Bridges Android mock stream and optional gateway SSE. Touches network/backend contract, no real auth.
**Score:** 4/8 — Blast radius: 2, Pattern novelty: 1, Security: 0, Reversibility: 1

## Mission

Add hybrid mock mode: Android can stream locally without backend, and optionally use local Node SSE gateway with same frame semantics. This keeps UI work unblocked while preserving realistic integration path.

## Dependencies

- **Task:** TP-004 (Streaming state model must exist)
- **Task:** TP-009 (SDUI contract must exist)

## Context to Read First

**Tier 2 (area context):**
- `taskplane-tasks/CONTEXT.md`

**Tier 3 (load only if needed):**
- `agents.md` — SSE gateway testing guide

## Environment

- **Workspace:** `android-client-shell/`, `gateway-orchestrator/`
- **Services required:** Optional local gateway on port 3000

## File Scope

- `android-client-shell/src/main/java/com/universal/messenger/network/StreamProcessor.kt`
- `android-client-shell/src/main/java/com/universal/messenger/network/MockStreamSource.kt`
- `android-client-shell/src/main/java/com/universal/messenger/model/AgentFrame.kt`
- `gateway-orchestrator/server.js`

## Steps

### Step 0: Preflight

- [ ] Android stream processor and gateway frame format reviewed
- [ ] TP-004/TP-009 output available or blocker documented

### Step 1: Hybrid stream source

- [ ] Add stream-source abstraction for local mock vs gateway SSE
- [ ] Ensure local mock emits text/thought/widget frames deterministically
- [ ] Align gateway mock frames with Android models where needed
- [ ] Add fallback/error behavior when gateway unavailable

**Artifacts:**
- `android-client-shell/src/main/java/com/universal/messenger/network/StreamProcessor.kt` (modified)
- `android-client-shell/src/main/java/com/universal/messenger/network/MockStreamSource.kt` (new)
- `gateway-orchestrator/server.js` (modified if needed)

### Step 2: Testing & Verification

- [ ] Run FULL test suite: `./test.sh`
- [ ] Build passes: `cd android-client-shell && ./gradlew assembleDebug` or document blocker
- [ ] Fix caused failures

### Step 3: Documentation & Delivery

- [ ] Update context if stream source architecture changes
- [ ] Discoveries logged

## Documentation Requirements

**Must Update:**
- `taskplane-tasks/CONTEXT.md` — log hybrid source structure if meaningful

**Check If Affected:**
- `agents.md`

## Completion Criteria

- [ ] Android supports local mock stream path
- [ ] Optional gateway SSE path remains compatible
- [ ] Unavailable gateway degrades cleanly

## Git Commit Convention

Use TP-010 prefix in all commits.

## Do NOT

- Add real LLM/API calls
- Make backend required for UI prototype
- Skip verification

---

## Amendments (Added During Execution)
