# Awwal Light Messenger Redesign Spec

## Goal

Rebuild Awwal as a light-first native Android messenger that combines all three approved references: clean chat structure, social agent warmth, and AI workspace cards.

## Official Component Basis

- Use native Jetpack Compose and Material 3, not a third-party UI kit.
- Material 3 theming remains the root: `MaterialTheme(colorScheme, typography, shapes)` with app-specific color, type, and shape roles.
- Use Material 3 components for semantic structure: `NavigationSuiteScaffold`/`NavigationBar`, `Surface`, `Card`/`ElevatedCard`/`OutlinedCard`, `AssistChip`, `OutlinedTextField`, and modal sheet-style action surfaces where useful.
- Use `LazyColumn`/`LazyRow` for chat lists, timelines, and avatar rails. Keep stable item keys for message/session state.

## Design Direction

Awwal is light-first. The main canvas should feel like a modern social messenger: warm off-white background, black primary actions, soft gray search/input surfaces, colorful agent avatars, and sparse dividers. Dark mode can remain as a secondary theme, but the first-run Android app should no longer force the midnight slate theme.

The home screen becomes a chat inbox:

- Greeting/header area: `Hi Mohsin`, active update count, overflow action.
- Horizontal agent rail: Add/New, Hermes, Aether, OpenClaw, Vault/future agents.
- Chat list: agent rows with avatar, title, preview, timestamp/unread/status.
- Bottom navigation: Home, Agents, Vault, with a central primary `+ New` action.

The chat screen becomes a messenger conversation:

- Header: back, avatar, agent name, role/status, overflow.
- Timeline: assistant messages left, user messages right, softer rounded bubbles, stable scrolling.
- Input: pill field, add button, voice button, send button, bottom-safe layout.
- Thought/SDUI content stays in timeline but becomes card-like and lighter.

AI workspace content follows the third reference:

- OCR summaries, itinerary maps, Gmail cards, budget charts, booking approvals, and thought pipeline cards should use document-like surfaces.
- Use clear labels such as `AI Assistant`, segmented controls for modes, and high-contrast primary/secondary actions.
- Cards should feel capable and precise without making the whole app look like a dashboard.

## Implementation Scope

1. Introduce light-first Awwal tokens and agent identity helpers.
2. Switch app runtime to light-first theme.
3. Redesign home inbox and agent rail.
4. Redesign chat header, chat bubbles, timeline background, and input bar.
5. Restyle shared Awwal card/header/pill primitives to work on light surfaces.
6. Preserve existing MVI, Room persistence, streaming, SDUI rendering, and gateway contracts.

## Testing

- Add a JVM unit test for agent visual identity mapping before implementing it.
- Run `./gradlew testDebugUnitTest`.
- Run `./gradlew assembleDebug`.
- Run `./test.sh`.
- Perform emulator visual smoke for launch, chat, agent switch, prompt streaming, itinerary/email/budget SDUI, attachments, and logcat crash check.

## References

- Android Material 3 in Compose: https://developer.android.com/develop/ui/compose/designsystems/material3
- Android adaptive navigation: https://developer.android.com/develop/ui/compose/layouts/adaptive/build-adaptive-navigation
- Android Compose lazy lists: https://developer.android.com/develop/ui/compose/lists
- Android Compose cards: https://developer.android.com/develop/ui/compose/components/card
