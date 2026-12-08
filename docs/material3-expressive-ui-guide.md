# Material 3 Expressive UI Guide (Awwal Android)

How Awwal builds its UI with Material 3 Expressive (M3E), surface by surface. Each section gives the rule
from the official documentation, how Awwal implements it today, and any gap that remains.

- Scope: `android-client-shell` only. The Gateway and Cloud web surfaces do not use Compose or React.
- Pinned versions (`android-client-shell/gradle/libs.versions.toml`): Compose BOM `2026.09.00`,
  `androidx.compose.material3:material3` and `material3-adaptive-navigation-suite` `1.5.0-beta02`,
  `androidx.compose.material3.adaptive` `1.3.0`, Navigation `2.10.2`, Kotlin `2.4.21`.
- Precedence: [`AGENTS.md`](../AGENTS.md) and the current source win over this guide. The links below are the
  official references for the pinned 1.5 line; check the release notes before applying newer guidance.
- Last verified: 2026-12-08, on a Pixel 9 API 37 emulator (portrait with gesture navigation, landscape with 3-button navigation)
  and a 1600x2560 tablet configuration (navigation rail).

## 1. Library status at our pin

| Fact | Source |
| --- | --- |
| Expressive APIs exist only in the material3 **1.5** line. 1.4 stable has none, so do not downgrade. | [Compose Material 3 releases](https://developer.android.com/jetpack/androidx/releases/compose-material3) |
| material3 **1.5.0 stable** shipped on 2026-11-18. We pin `1.5.0-beta02`. Moving to stable is recommended but is a dependency change; follow the steps in [`OFFICIAL_DOCUMENTATION.md`](OFFICIAL_DOCUMENTATION.md). | same |
| Stable in 1.5: `MaterialExpressiveTheme`, `ListItem(onClick)` / `SegmentedListItem`, flexible app bars, FAB menu, floating toolbars, `ButtonGroup`, `ShortNavigationBar`, `WideNavigationRail`, `PullToRefreshBox`. | same |
| Still experimental: `LoadingIndicator`, `PullToRefreshDefaults.LoadingIndicator` and `MaterialShapes` (`@ExperimentalMaterial3ExpressiveApi`); `AppBarWithSearch`, `ModalBottomSheet`, `rememberBottomSheetState` and tooltips (`@ExperimentalMaterial3Api`); `ListDetailPaneScaffold` (`@ExperimentalMaterial3AdaptiveApi`). | same |
| Deprecated in 1.5 and **not to be added**: `ListItem(headlineContent = …)` (use the content-slot `ListItem`), `TopSearchBar` (use `AppBarWithSearch`), the older `SearchBar` overloads (use `SearchBar(state)`), `TabRow` / `ScrollableTabRow` (use `PrimaryTabRow` / `SecondaryTabRow` and the scrollable variants), `mediumTopAppBarColors` / `largeTopAppBarColors` / `centerAlignedTopAppBarColors` (use `topAppBarColors`), the no-argument scroll behaviours, `rememberModalBottomSheetState` (use `rememberBottomSheetState`), the content-lambda `AlertDialog` (use `BasicAlertDialog`), and `LocalMotionScheme` (removed). | same |

Opt-in rule (AGENTS.md): put `@OptIn` on the composable that needs it, never file-wide or module-wide.

## 2. Theme, color, type, shape, motion

**Official rule.** Use one `MaterialExpressiveTheme` at the root. Read roles from `MaterialTheme.colorScheme`,
`typography`, `shapes` and `motionScheme`. Do not hard-code values.
([Material Design 3 in Compose](https://developer.android.com/develop/ui/compose/designsystems/material3))

**Awwal today.**

- `UniversalMessengerTheme` (`ui/theme/Theme.kt`) is the only theme owner.
- Colors: the branded light/dark scheme, or the dynamic scheme on API 31+ when the user enables it in
  Settings > Appearance.
- Type and shapes: the expressive defaults.
- Motion: `MotionScheme.expressive()`.
- `LocalAwwalTokens.current` adds only spacing and success/warning colors. Errors use `colorScheme.error*`.

**Rules.**

- Never nest a second, unconfigured `MaterialExpressiveTheme`. It resets brand, dark mode, type, shape and motion.
- Use `MaterialTheme.motionScheme.defaultSpatialSpec()` / `fastEffectsSpec()` and related specs. Do not scatter
  `tween(300)` literals.
- Icons are Material Symbols Rounded vector drawables through `AwwalIcons`. Never add `material-icons-extended`.

**Gap.** None.

## 3. Navigation: bar, rail, and the "tabs" question

**Official rule.**

- Use `NavigationSuiteScaffold` and let `NavigationSuiteScaffoldDefaults.navigationSuiteType(adaptiveInfo)` choose:
  - a short navigation bar when the window width **or** height is compact;
  - a navigation rail otherwise.
- A bar holds 3–5 destinations; a rail holds 3–7.
- The primary FAB belongs in the scaffold's `primaryActionContent`. On a rail it sits at the top of the rail.
- ([Build adaptive navigation](https://developer.android.com/develop/ui/compose/layouts/adaptive/build-adaptive-navigation),
  [Navigation bar](https://developer.android.com/develop/ui/compose/components/navigation-bar),
  [Navigation rail](https://developer.android.com/develop/ui/compose/components/navigation-rail))

**Awwal today** (`ui/shell/AwwalAppShell.kt`, `AwwalNavigationSuite`).

- One scaffold wraps the `NavHost`.
- Three top-level destinations: Home, Agents, Settings, each with outlined and filled icons.
- `navigationSuiteType(currentWindowAdaptiveInfoV2())` picks the layout.
- `NavigationSuiteScaffoldState.hide()` animates the suite away in Chat.
- Settings stays selected on Vault and System status.

**FAB placement.**

- The scaffold aligns the FAB to the window edge but does **not** inset it. The FAB therefore applies
  `WindowInsets.safeDrawing.only(Horizontal)` itself. Otherwise, in landscape with 3-button navigation it sits under the system bar.
- On bar layouts, the shell reserves `PrimaryActionClearance` (72dp: a 56dp FAB plus its 16dp margin) in the
  bottom padding it passes to each screen.

**Top-level destinations are not tabs.** Home, Agents and Settings are destinations in the navigation suite.
They must never become a `TabRow`. Use other controls by content type:

| Need | Component | Reference |
| --- | --- | --- |
| Peer views of the same content (e.g. Chats vs Files inside one screen) | `PrimaryTabRow` (top level) or `SecondaryTabRow` (nested). Never the deprecated `TabRow`. | [Tabs](https://developer.android.com/develop/ui/compose/components/tabs) |
| Pick one of 2–5 options that filter or switch a view | Connected `ButtonGroup` with `ToggleButton`s (the Expressive replacement for segmented buttons); `SingleChoiceSegmentedButtonRow` is still supported | [Button groups](https://developer.android.com/develop/ui/compose/components/button-group), [Segmented button](https://developer.android.com/develop/ui/compose/components/segmented-button) |
| Optional filters that can combine | `FilterChip` | [Chips](https://developer.android.com/develop/ui/compose/components/chip) |
| Settings choice (e.g. theme) | Segmented button or selectable list rows | same |

**Gap.** None in navigation.

## 4. Top app bars and headers

**Official rule.**

- Use a top app bar for the screen title and actions: small, medium/large flexible, or search.
- Its title is the single strongest heading on screen.
- Use `TopAppBarDefaults.topAppBarColors(...)`.
- For collapsing bars, pass a scroll behaviour with an explicit state.
- ([App bars](https://developer.android.com/develop/ui/compose/components/app-bars))

**Awwal today.** Home, Agents, Settings, Vault and System status share one header, `AwwalTopAppBar` (`ui/theme/AwwalLayout.kt`):

- It is a pinned small `TopAppBar`.
- Its container is the window background color, so the header blends into the page.
- The title is `AwwalAppBarTitle`: `titleLarge`, bold, one line with ellipsis, and `semantics { heading() }`.
- `includeStatusBarsPadding` is false when the parent `Scaffold` already handles window insets.
- Actions are `IconButton`s, each wrapped in `AwwalTooltip` with a content description.

Below the header:

- Section headings use `AwwalSectionTitle`: `titleMedium`, SemiBold, `colorScheme.primary`, and a heading
  semantic. They read as clearly subordinate to the page title, following M3 list subheaders.
- Chat keeps its own `ChatHeader` (`TopAppBar` with agent identity and status). In-chat search swaps it for `AppBarWithSearch`.

**Alignment rule** (fixed in this pass).

- The horizontal `safeDrawing` inset is applied **once**, by `AdaptiveContentWidth`, which also consumes it.
- The header and content therefore share one left edge in every orientation.
- Before this pass the inset was applied by both the top bar and the content, so in landscape titles sat about 57dp
  to the right of the content.

**Gaps.**

- Home search is an `OutlinedTextField` placed in the top bar. M3 1.5 offers `AppBarWithSearch` with `SearchBar(state)`,
  which Chat already uses. Migrate when Home search is next touched. It needs its own state, animation and test pass.
- No screen uses a scroll behaviour, which is intentional because the headers are pinned. If a collapsing medium or
  large flexible app bar is added later, pass `TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())`.
  The no-argument overloads are deprecated.

## 5. Lists and Settings

**Official rule.**

- Use `ListItem(onClick = …)` for interactive rows. The content-slot overload is the current API.
- Use `SegmentedListItem` with `ListItemDefaults.segmentedShapes(index, count)` for the Expressive grouped-list look.
- A row should do one thing. Rows must keep 48dp touch targets. Toggles belong in the trailing slot with the whole
  row clickable.
- ([Lists](https://developer.android.com/develop/ui/compose/lists),
  [Accessibility defaults](https://developer.android.com/develop/ui/compose/accessibility/api-defaults))

**Awwal today.**

- Settings groups are `AwwalTonalGroup` (a `surfaceContainer` `Surface` with `shapes.extraLarge`).
- Inside a group, rows are `AwwalActionRow` / `AwwalSelectableRow` (`ListItem(onClick)` with at least 72dp height and an
  `AwwalIconContainer` leading icon), separated by `AwwalGroupDivider`.
- Truthful selection semantics apply only to genuine single-choice rows.
- Agents and the Hermes command list use `SegmentedListItem` with `segmentedShapes`.
- Home conversation rows are `SegmentedListItem`s with swipe-to-pin/archive and accessibility custom actions.
- Appearance > Theme uses `SingleChoiceSegmentedButtonRow`.

**Screen layout rules.**

- Wrap the readable column in `AdaptiveContentWidth`: full width on phones, at most 720dp from 600dp wide.
- Apply `AwwalTabLayout.horizontalPadding` as start/end padding on the list.
- Pass the shell's bottom padding as **content padding** with `contentPadding = awwalTabListPadding(bottomPadding)`,
  never as a layout `padding` modifier.
  - Layout padding shrinks the viewport. Over a navigation bar plus the FAB clearance, a short landscape window
    then leaves almost no room and the last rows clip.
  - Content padding scrolls with the list, so the last row can still scroll clear of the FAB.
- A scrolling `Column` puts the bottom padding *inside* its scroll content, for the same reason.
- Do not size content-height items with `fillParentMaxHeight(fraction)` or `fillMaxHeight(fraction)`. A fixed fraction of a
  short landscape viewport clips titles and buttons. Let the item wrap its content and add vertical padding.
  The Vault locked state and the Home empty state follow this rule.

**Gap.**

- Settings uses tonal groups with dividers rather than `SegmentedListItem` segments. This is valid M3 and consistent
  across Settings. A move to segmented shapes would be a visual change, not a fix.

## 6. Floating action button

**Official rule.**

- Use one primary FAB per screen for the most important action, with tooltip/content-description parity.
- Expressive sizes are FAB, medium FAB and large FAB. A FAB menu holds 2–6 related actions.
- ([FAB](https://developer.android.com/develop/ui/compose/components/fab),
  [FAB menu](https://developer.android.com/develop/ui/compose/components/fab-menu))

**Awwal today.**

- A standard `FloatingActionButton` ("Open setup") sits in `primaryActionContent`, with haptic feedback and an
  `AwwalTooltip`.
- It shows only while the navigation suite is visible.

**Gap.** None. A FAB menu applies only if setup ever gains several entry actions.

## 7. Sheets and dialogs

**Official rule.**

- Use `ModalBottomSheet` with `rememberBottomSheetState(initialValue, enabledValues)`.
- After `sheetState.hide()` finishes, remove the sheet from composition: `invokeOnCompletion { if (!isVisible) show = false }`.
- Dialogs use `AlertDialog(onDismissRequest, confirmButton, …)`, or `BasicAlertDialog` for custom content.
- Destructive actions need confirmation or undo.
- ([Bottom sheets](https://developer.android.com/develop/ui/compose/components/bottom-sheets),
  [Dialogs](https://developer.android.com/develop/ui/compose/components/dialog))

**Awwal today.**

- `HermesInputBar` and the Agents details sheet use `rememberBottomSheetState`. The Agents sheet was migrated off the
  deprecated `rememberModalBottomSheetState` in this pass.
- The sheet is removed from composition after `hide()`.
- Every dialog uses the slot-based `AlertDialog`.
- Agent removal and Vault actions confirm first. Home swipe actions offer Undo.

**Gap.** None.

## 8. Loading and pull to refresh

**Official rule.**

- Use the Expressive `LoadingIndicator` for indeterminate waits under about 5 seconds.
- Use linear or circular progress indicators for determinate or long progress.
- Use `PullToRefreshBox` with the Expressive indicator for refresh.
- ([Loading indicator](https://developer.android.com/develop/ui/compose/components/loading-indicator),
  [Pull to refresh](https://developer.android.com/develop/ui/compose/components/pull-to-refresh))

**Awwal today.**

- `AwwalExpressiveLoadingIndicator` and `AwwalLoadingState` wrap `LoadingIndicator`.
- `AwwalPullToRefreshBox` wraps `PullToRefreshBox` with `PullToRefreshDefaults.LoadingIndicator`. Home, Agents and
  System status use it, and each also has a Refresh action.
- Determinate update downloads, the onboarding progress and generative-UI progress use `LinearProgressIndicator`,
  which is correct for measured progress.

**Gap.** None.

## 9. List–detail (Chat)

**Official rule.**

- Use `ListDetailPaneScaffold` with `rememberListDetailPaneScaffoldNavigator`: one pane when compact, two when space allows.
- The app's navigation owns system Back unless pane navigation is the source of truth.
- ([List-detail layouts](https://developer.android.com/develop/ui/compose/layouts/adaptive/list-detail))

**Awwal today.**

- Chat is a typed `NavHost` destination that hosts `ListDetailPaneScaffold`.
- `NavHost` owns system and gesture Back, so Chat returns to its origin (Home or Agents).
- Resizing keeps the active agent and session.

**Gap.** None.

## 10. Edge-to-edge and insets

**Official rule.**

- Draw edge to edge, then let each component consume the insets it owns.
- `Scaffold` and `TopAppBar` handle the top. A navigation bar handles the bottom. Content handles side insets once.
- Never apply the same inset twice.
- ([Material insets](https://developer.android.com/develop/ui/compose/system/material-insets); project skill
  `.agents/skills/edge-to-edge`)

**Awwal inset map.**

| Edge | Owner |
| --- | --- |
| Status bar (top) | Screen `Scaffold` / `AwwalTopAppBar` |
| Navigation bar (bottom, bar layout) | `NavigationSuiteScaffold` short navigation bar |
| Horizontal (landscape system bar, cutouts) for content and headers | `AdaptiveContentWidth`, applied once and consumed |
| Horizontal for the FAB | The FAB's own `safeDrawing.only(Horizontal)` padding |
| Bottom clearance above the bar and FAB | Shell `bottomPadding`, as list content padding |
| IME (Chat composer) | Chat composer `imePadding` |

## 11. Accessibility checklist

- Every screen title and section title has `heading()` semantics, so TalkBack users can jump between headings.
  `TopLevelHeaderTest` covers this.
- Icon-only buttons have a content description and an `AwwalTooltip`.
- Status text uses `stateDescription`, and expandable activity rows announce their state.
- Touch targets are at least 48dp. List rows are at least 72dp.
- Light and dark parity, WCAG AA contrast, and a 200% font scale (titles are single-line with ellipsis; rows wrap).

## 12. Audit summary (this pass)

Fixed:

| # | Problem | Fix |
| --- | --- | --- |
| 1 | In landscape with 3-button navigation, the FAB sat under the system navigation bar | FAB applies its own horizontal `safeDrawing` inset |
| 2 | Titles and actions were about 57dp out of line with the content in landscape (inset applied twice) | Horizontal inset applied once and consumed in `AdaptiveContentWidth` |
| 3 | Last rows on Home, Agents and Vault were clipped behind the bar and FAB on short windows | Bottom padding moved from layout padding to list `contentPadding` (`awwalTabListPadding`) |
| 4 | Home empty state was invisible in landscape | Scrollable canvas with bottom padding inside the scroll; artwork shown only when the height allows |
| 5 | Vault locked-state title and Unlock button were clipped in landscape | Removed `fillParentMaxHeight(0.68f)`; the item wraps its content with vertical padding |
| 6 | Five screens had different header implementations, including a large bar on System status | Shared `AwwalTopAppBar` and `AwwalAppBarTitle` |
| 7 | Screen titles and section titles had no heading semantics | `heading()` on both, covered by unit and instrumented tests |
| 8 | Section titles competed with page titles | `AwwalSectionTitle` set to `titleMedium`, primary, SemiBold |
| 9 | Vault icon buttons had no tooltips | `AwwalTooltip` on Back and Lock |
| 10 | The unused `HomeChatPlaceholder` composable remained in the shell | Removed |
| 11 | The Agents sheet used the deprecated `rememberModalBottomSheetState` | `rememberBottomSheetState` with explicit `enabledValues` |

Open (recommendations, not bugs):

- Move to material3 **1.5.0 stable** (with the navigation suite in lockstep) and update `OFFICIAL_DOCUMENTATION.md` in the same change.
- Move Home search to `AppBarWithSearch` / `SearchBar(state)`.
- Optionally move the Home All/Pinned/Archived filter and the Appearance theme picker from
  `SingleChoiceSegmentedButtonRow` to a connected `ButtonGroup` of `ToggleButton`s, the Expressive successor.
- Optionally restyle Settings groups with `SegmentedListItem` segments to match Agents.
- Remaining experimental opt-ins are expected at this pin (sheets, tooltips, `AppBarWithSearch`, `LoadingIndicator`,
  `ListDetailPaneScaffold`). Keep each local to the composable that needs it.

## 13. Verification recipe

```bash
cd android-client-shell
./gradlew testDebug lintDebug assembleDebug --no-daemon
./gradlew connectedDebugAndroidTest --no-daemon
```

Then on an emulator or device:

- Portrait and landscape with both gesture and 3-button navigation:
  - titles line up with content;
  - the FAB is clear of the system bars;
  - the last list row scrolls clear of the FAB.
- A tablet-size window (for example `adb shell wm size 1600x2560` plus `wm density 320`):
  - navigation rail with the FAB in the rail;
  - content centered at a maximum of 720dp.
- Reset afterwards with `adb shell wm size reset` and `adb shell wm density reset`.
- Run the Required Smoke Checks in [`AGENTS.md`](../AGENTS.md).
