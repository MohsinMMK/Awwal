# Awwal Light Messenger Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the approved A+B+C light-first Awwal messenger redesign in the existing native Android Compose app.

**Architecture:** Keep the current MVI, Room, gateway, and SDUI pipeline intact. Add a small visual identity layer, update theme tokens, and restyle shell/chat/input primitives so existing screens inherit the new design without rewriting business logic.

**Tech Stack:** Kotlin, Jetpack Compose, Material 3, Material3 adaptive navigation, Room, Ktor, JUnit.

---

## File Structure

- Modify `android-client-shell/src/main/java/com/universal/messenger/MainActivity.kt`: stop forcing dark mode.
- Modify `android-client-shell/src/main/java/com/universal/messenger/ui/theme/Color.kt`: add warm light messenger palette and richer agent accents.
- Modify `android-client-shell/src/main/java/com/universal/messenger/ui/theme/HermesTokens.kt`: expose light-first app tokens.
- Modify `android-client-shell/src/main/java/com/universal/messenger/ui/theme/HermesProUi.kt`: restyle backdrop, cards, section headers, pills.
- Create `android-client-shell/src/main/java/com/universal/messenger/ui/theme/AgentVisualIdentity.kt`: deterministic agent avatar colors/labels.
- Test `android-client-shell/src/test/java/com/universal/messenger/ui/theme/AgentVisualIdentityTest.kt`.
- Modify `android-client-shell/src/main/java/com/universal/messenger/ui/shell/HermesAppShell.kt`: redesign home inbox, add avatar rail and warm row cards.
- Modify `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatHeader.kt`: messenger header with avatar and lighter surfaces.
- Modify `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatShell.kt`: light background and lighter return button.
- Modify `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatTimeline.kt`: keep lazy list and stable keys, tune spacing.
- Modify `android-client-shell/src/main/java/com/universal/messenger/ui/chat/ChatBubble.kt`: social chat bubbles.
- Modify `android-client-shell/src/main/java/com/universal/messenger/ui/input/HermesInputBar.kt`: bottom pill input and bright action controls.

## Task 1: Agent Visual Identity

**Files:**
- Create: `android-client-shell/src/main/java/com/universal/messenger/ui/theme/AgentVisualIdentity.kt`
- Test: `android-client-shell/src/test/java/com/universal/messenger/ui/theme/AgentVisualIdentityTest.kt`

- [ ] Write a failing unit test asserting Hermes, Aether, OpenClaw, and unknown fallback labels/accent names.
- [ ] Run `cd android-client-shell && ./gradlew testDebugUnitTest --tests com.universal.messenger.ui.theme.AgentVisualIdentityTest`; expect failure because the class does not exist.
- [ ] Implement `AgentVisualIdentity` and `agentVisualIdentityFor`.
- [ ] Re-run the same test; expect pass.

## Task 2: Light Theme Foundation

**Files:**
- Modify: `MainActivity.kt`
- Modify: `Color.kt`
- Modify: `HermesTokens.kt`
- Modify: `HermesProUi.kt`

- [ ] Change `UniversalMessengerTheme(darkTheme = true)` to light-first.
- [ ] Add warm light palette values: canvas, surface, elevated surface, input, border, black primary, mint/coral/gold/lavender accents.
- [ ] Point shared card/header/pill primitives at light tokens.
- [ ] Run unit tests and assemble.

## Task 3: Home Messenger Shell

**Files:**
- Modify: `HermesAppShell.kt`

- [ ] Add a horizontal agent rail above the inbox list.
- [ ] Restyle `HomeInboxScreen` with greeting, active count, `Chats`, and soft row cards.
- [ ] Use `agentVisualIdentityFor` in rows.
- [ ] Keep `LazyColumn` stable keys unchanged.
- [ ] Run unit tests and assemble.

## Task 4: Chat Surface

**Files:**
- Modify: `ChatHeader.kt`
- Modify: `ChatShell.kt`
- Modify: `ChatTimeline.kt`
- Modify: `ChatBubble.kt`
- Modify: `HermesInputBar.kt`

- [ ] Restyle header as back + avatar + agent identity + menu.
- [ ] Restyle bubbles as light messenger bubbles.
- [ ] Restyle input bar as pill controls with black send action.
- [ ] Keep send/attachment/voice callbacks unchanged.
- [ ] Run unit tests and assemble.

## Task 5: Verification

**Files:**
- No production file changes unless verification finds defects.

- [ ] Run `cd android-client-shell && ./gradlew testDebugUnitTest`.
- [ ] Run `cd android-client-shell && ./gradlew assembleDebug`.
- [ ] Start gateway and run `./test.sh`.
- [ ] Boot emulator, install APK, visually smoke Home, Chat, Agent switch, normal stream, itinerary, email, budget, attachment/OCR, and logcat crash buffer.

## Self-Review

- The plan covers all approved A+B+C references.
- It uses official Material 3 Compose primitives already in the app.
- It does not alter gateway, Room schema, or streaming contracts.
- It includes a failing-test-first task for the new deterministic visual identity layer.
