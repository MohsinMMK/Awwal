# Awwal app-wide design QA

## Visual direction

- Product: **Awwal** (not Hermes; Hermes is an optional connected agent).
- Public design references:
  - `https://design.google/library/gemini-ai-visual-design`
  - `https://m3.material.io/blog/building-with-m3-expressive`
- Device baseline used during QA: Pixel 9 AVD, 1080 x 2424 portrait; adaptive landscape also checked.
- Local screenshot paths from operator machines are intentionally omitted (not portable across agents).

The implementation translates the references into an Awwal-native system instead of copying unrelated profile or Android system-settings content. It keeps the references' large hierarchy, grouped tonal surfaces, generous shape language, clear icon containment, and progressive disclosure, then applies a Gemini-inspired violet/lilac palette and expressive motion through official Material 3 Expressive components (navigation suite, segmented list items, loading indicator, FABs) with Material Symbols icons.

## Screen and flow coverage

- Home: Awwal title, interactive search, overflow menu, conversation rows, filtering/search states, and a vertically centered empty state without an unnecessary CTA.
- Agents: gateway-owned connected-agent truth in a `SegmentedListItem` list with an agent details sheet (aliases, default agent, commands/capabilities, remove), pull to refresh, and a centered empty state.
- Settings: Connection, Chat, Appearance, Advanced, and About groups; focused sheets for configuration; contextual notification permission; diagnostics, audit activity, and Vault routing.
- Vault: lock state, masked sensitive values, secure copy behavior, confirmation for destructive actions, and server-owned credential messaging.
- Setup and scanner: account setup (Sign in -> Add VPS/Connect -> Install -> Verify -> Chat); the four-step QR/paste wizard is Advanced recovery only, with one-time-code-only QR/paste handling, camera permission and lifecycle handling, verification, and completion.
- Chat: adaptive list-detail navigation, official app-bar/back behavior, selectable messages, streaming and activity states, approvals, retry/stop, command and attachment capability gating, menus, sheets, and composer states.
- Shell: one `NavigationSuiteScaffold` around the `NavHost` (short navigation bar on compact windows, navigation rail on wider windows), animated hiding in Chat, and system/predictive Back ownership.

## Responsive and accessibility checklist

Screenshots from earlier operator QA runs were local-only and are not stored in the repository. Re-capture on a device or emulator for each UI release:

- Light and dark portrait on Home, Settings, and post-setup Chat.
- 200% font scale: text reflows without clipping and the nonessential illustration yields to content.
- Landscape/adaptive: navigation rail labels and centered content remain usable.
- Interaction targets remain at least 48dp, icon controls have semantic labels, state descriptions are exposed, and runtime colors use `MaterialTheme.colorScheme`/`LocalAwwalTokens` for light-dark parity.

## Data and behavior quality

- Room schema v11 (exported JSON schemas 2–11 under `android-client-shell/schemas/`) scopes agents, sessions, messages, thoughts, drafts, inbox summaries, and retry state to the exact gateway identity.
- Migrations 2 to 11, legacy adoption, A to B to A isolation, auto-generated IDs, and fail-closed collision behavior are covered on device.
- Foreground delivery and WorkManager share exact leases with heartbeat ownership, cancellation-safe orphan recovery, KEEP reconciliation, atomic response persistence, and deletion-aware work cancellation.
- Setup attempts are generation-owned; transient preferences use `collectLatest`, and superseded persistence restores the exact prior override state.
- Gateway bearer authorization is restricted to the normalized exact origin, and sensitive setup/Vault/audit content is redacted or masked.

## Verification

- Tests, lint and debug assembly last re-run 2026-12-08, after the Material 3 Expressive header and inset pass ([`docs/material3-expressive-ui-guide.md`](docs/material3-expressive-ui-guide.md)); the cold-launch and visual-comparison bullets are from the earlier QA pass.
- Unit tests: 705 passed.
- Instrumentation tests: 38 passed on a Pixel 9 API 37 emulator.
- Android lint: zero errors.
- Debug APK assembly: passed (release assembly not re-run in this pass).
- Runtime: cold launch succeeded with no AndroidRuntime fatal errors.
- Visual comparison: reviewed at original resolution; no actionable P0, P1, or P2 visual difference remains.

final result: passed
