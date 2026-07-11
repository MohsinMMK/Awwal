# Awwal app-wide design QA

## Visual direction

- Product references:
  - `/var/folders/x7/9mg5rs6x1bqg971bch0m8fhm0000gn/T/codex-clipboard-b5404898-a730-40da-a1a1-b375f082cf5d.png`
  - `/var/folders/x7/9mg5rs6x1bqg971bch0m8fhm0000gn/T/codex-clipboard-b6bd6fbe-c899-4fd8-ae58-310003b2dc0c.png`
  - `https://design.google/library/gemini-ai-visual-design`
  - `https://m3.material.io/blog/building-with-m3-expressive`
- Device: Pixel 9 AVD, 1080 x 2424 portrait; adaptive landscape also checked.
- Comparison evidence: `/tmp/awwal-settings-comparison.png`.

The implementation translates the references into an Awwal-native system instead of copying unrelated profile or Android system-settings content. It keeps the references' large hierarchy, grouped tonal surfaces, generous shape language, clear icon containment, and progressive disclosure, then applies a Gemini-inspired violet/lilac palette and expressive motion through app-owned Material 3 wrappers.

## Screen and flow coverage

- Home: Awwal title, interactive search, overflow menu, conversation rows, filtering/search states, and a vertically centered empty state without an unnecessary CTA.
- Agents: gateway-owned connected-agent truth, canonical expressive agent cards, commands/capabilities, refresh/remove actions, and a centered empty state.
- Settings: Connection, Chat, and Advanced groups; focused sheets for configuration; contextual notification permission; diagnostics, audit activity, and Vault routing.
- Vault: lock state, masked sensitive values, secure copy behavior, confirmation for destructive actions, and server-owned credential messaging.
- Setup and scanner: four-step guided flow, one-time-code-only QR/paste handling, camera permission and lifecycle handling, verification, and completion.
- Chat: adaptive list-detail navigation, official app-bar/back behavior, selectable messages, streaming and activity states, approvals, retry/stop, command and attachment capability gating, menus, sheets, and composer states.
- Shell: expressive floating dock on compact windows, Navigation Suite on wider windows, chat-specific dock hiding, and system/predictive Back ownership.

## Responsive and accessibility evidence

- Light portrait: `/tmp/awwal-final-home-empty-light.png`, `/tmp/awwal-final-settings-light.png`, `/tmp/awwal-final-after-setup.png`.
- Dark portrait: `/tmp/awwal-final-home-empty-dark.png`, `/tmp/awwal-final-settings-dark.png`.
- 200% font scale: `/tmp/awwal-final-home-font200-dark.png`; text reflows without clipping and the nonessential illustration yields to content.
- Landscape/adaptive: `/tmp/awwal-final-home-landscape-light.png`; Navigation Suite labels and centered content remain usable.
- Interaction targets remain at least 48dp, icon controls have semantic labels, state descriptions are exposed, and runtime colors use `MaterialTheme.colorScheme`/Awwal tokens for light-dark parity.

## Data and behavior quality

- Room schema v8 scopes agents, sessions, messages, thoughts, drafts, inbox summaries, and retry state to the exact gateway identity.
- Migration 2 to 8, legacy adoption, A to B to A isolation, auto-generated IDs, and fail-closed collision behavior are covered on device.
- Foreground delivery and WorkManager share exact leases with heartbeat ownership, cancellation-safe orphan recovery, KEEP reconciliation, atomic response persistence, and deletion-aware work cancellation.
- Setup attempts are generation-owned; transient preferences use `collectLatest`, and superseded persistence restores the exact prior override state.
- Gateway bearer authorization is restricted to the normalized exact origin, and sensitive setup/Vault/audit content is redacted or masked.

## Verification

- Unit tests: 119 passed.
- Instrumentation tests: 22 passed on the running emulator.
- Android lint: zero errors.
- Debug and release APK assembly: passed.
- Runtime: cold launch succeeded with no AndroidRuntime fatal errors.
- Visual comparison: reviewed at original resolution; no actionable P0, P1, or P2 visual difference remains.

final result: passed
