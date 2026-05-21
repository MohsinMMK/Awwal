# TP-012: Motion Scroll Polish — Status

**Current Step:** Step 3: Documentation & Delivery
**Status:** ✅ Complete
**Last Updated:** 2026-05-21
**Review Level:** 1
**Review Counter:** 2
**Iteration:** 1
**Size:** M

---

### Step 0: Preflight
**Status:** ✅ Complete

- [x] Chat timeline structure reviewed
- [x] Animation APIs/imports available or blockers documented

---

### Step 1: Timeline motion and scroll polish
**Status:** ✅ Complete

- [x] Subtle entry transitions added
  - Plan: add `ui/motion/TimelineMotion.kt` with token-duration `HermesTimelineMotionItem` using stable `AnimatedVisibility`, small vertical offset, fade, no infinite/repeating motion; wire default `ChatTimeline.timelineItem` through helper so all `ChatShell` consumers get motion, and remove preview-local duplicate.
- [x] Return-to-bottom affordance added
  - Plan: derive `isAtBottom`/`showReturnToBottom` from `LazyListState`; auto-scroll only when near bottom or streaming item appears, suppress scroll stealing when user reads older messages; add restrained FAB overlay in `ChatShell` that animates in and calls `animateScrollToItem(lastIndex)`.
- [x] Header/background scroll state treatment added if feasible
  - Plan: derive scrolled flag from `LazyListState.firstVisibleItemIndex/firstVisibleItemScrollOffset`; pass to `ChatHeader(isScrolled)` for subtle surface alpha/elevation/border shift only.
- [x] Animations kept accessible/restrained
  - Plan: use existing Hermes motion tokens/short tweens, stable LazyColumn keys, small offsets, no flashy/cyber effects, no re-trigger from streaming text recomposition.
- [x] Verification plan captured
  - Plan: run `./test.sh`; run `cd android-client-shell && ./gradlew assembleDebug` or document known missing wrapper blocker from CONTEXT.md.

---

### Step 2: Testing & Verification
**Status:** ✅ Complete

- [x] FULL test suite passing
- [x] Android build passes or blocker documented
- [x] All failures fixed

---

### Step 3: Documentation & Delivery
**Status:** ✅ Complete

- [x] Context updated if needed
- [x] Discoveries logged

---

## Reviews

| # | Type | Step | Verdict | File |
|---|------|------|---------|------|
| R001 | Plan | 1 | REQUEST CHANGES | .reviews/R001-plan-step1.md |

---

## Discoveries

| Discovery | Disposition | Location |
|-----------|-------------|----------|
| Timeline motion helpers now centralized under `ui/motion/TimelineMotion.kt`; chat shell owns scroll/FAB/header state. | Logged in CONTEXT.md | `android-client-shell/src/main/java/com/universal/messenger/ui/motion/TimelineMotion.kt` |
| Android Gradle wrapper still missing, preventing assembleDebug verification. | Blocker documented | `android-client-shell/` |

---

## Execution Log

| Timestamp | Action | Outcome |
|-----------|--------|---------|
| 2026-05-21 | Task staged | PROMPT.md and STATUS.md created |
| 2026-05-21 18:59 | Task started | Runtime V2 lane-runner execution |
| 2026-05-21 18:59 | Step 0 started | Preflight |
| 2026-05-21 19:05 | Worker iter 1 | done in 322s, tools: 77 |
| 2026-05-21 19:05 | Task complete | .DONE created |

---

## Blockers

- Android build unavailable: `cd android-client-shell && ./gradlew assembleDebug` failed with `/bin/bash: ./gradlew: No such file or directory`; known scaffold/wrapper gap already logged in `taskplane-tasks/CONTEXT.md`.
| 2026-05-21 19:01 | Review R001 | plan Step 1: UNKNOWN |
| 2026-05-21 19:02 | Review R002 | plan Step 1: APPROVE |
