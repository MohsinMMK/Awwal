# Awwal 1.2.1 Release Readiness

Version source of truth: `versionName = 1.2.1`, `versionCode = 35`. Patch release on top of
[1.2.0](release-readiness-1.2.0.md); no new features, no gateway or cloud changes, no dependency changes.

## Included

Android UI fixes from the Material 3 Expressive audit ([`../material3-expressive-ui-guide.md`](../material3-expressive-ui-guide.md), section 12):

- **Landscape and 3-button navigation**: the setup FAB no longer sits under the system navigation bar, and headers
  line up with content (horizontal safe-drawing inset applied once in `AdaptiveContentWidth`).
- **Short windows**: last rows on Home, Agents and Vault are no longer clipped behind the bar and FAB; the Home empty
  state and the Vault locked state are visible in landscape.
- **Headers**: Home, Agents, Settings, Vault and System status share `AwwalTopAppBar`; screen and section titles carry
  heading semantics for TalkBack; section titles use `titleMedium`.
- **Smaller items**: tooltips on the Vault icon buttons, the unused `HomeChatPlaceholder` removed, and the Agents sheet
  moved off the deprecated `rememberModalBottomSheetState`.

Docs: the Material 3 Expressive UI guide, missing official component links, and manuals synced with the code.

## Gates

- Unit tests: 705 passed.
- Instrumentation tests: 38 passed on a Pixel 9 API 37 emulator.
- Android lint: 0 errors (4 pre-existing warnings).
- Release assembly: passed locally (`assembleRelease`, `assets/dexopt/baseline.prof` present); the signed APK comes
  from the `v1.2.1` release workflow run.

## Not verified on a device in this pass

- Chat two-pane layout on a tablet, the setup sheet, dark theme, and opening the Agents sheet on device (covered by
  unit tests only).

## Upgrade

Install the signed APK over 1.2.0 (same signing key and `applicationId`). Update-channel status is in
[`../android-self-update.md`](../android-self-update.md).
