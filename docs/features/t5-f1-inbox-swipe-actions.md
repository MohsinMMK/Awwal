# T5-F1 — Swipe actions on inbox rows, with Undo and accessible custom actions (Android)

Track: T5 manage UI. Component: `android-client-shell/`.

## What it does (user-facing)

- On Home, swiping a conversation row **start → end** (right in LTR) toggles **Pin / Unpin**.
  Past the 56 dp threshold a `secondaryContainer` background shows a Keep / Keep-off icon and the
  label "Pin" / "Unpin". On release the row settles back and the "Pinned" pill appears or
  disappears.
- Swiping **end → start** archives the chat (All and Pinned filters) or unarchives it (Archived
  filter). The background is `tertiaryContainer` with an Archive / Unarchive icon. The row animates
  out of the current filter (`Modifier.animateItem()`), and a Snackbar says "Chat archived" or
  "Chat moved to inbox" with **Undo** and a dismiss (×) action. Undo restores the previous state.
- In the Archived filter the pin direction is disabled (pinned items exclude archived ones).
- A `GestureThresholdActivate` haptic fires when the swipe crosses the threshold.
- Alternatives stay available: long press and the trailing "Conversation actions" menu (Pin and
  Archive; Archive from the menu shows the same Undo Snackbar), plus **new** TalkBack / Switch
  Access custom actions "Pin"/"Unpin" (omitted when archived) and "Archive"/"Unarchive".
- Only one Snackbar shows at a time: a new archive dismisses the previous Snackbar first. Each
  Undo captures its own row and target state.

## How it works

- `ui/shell/HomeInboxScreen.kt`
  - `HomeInboxScreen` owns one `SnackbarHostState` (shared with T5-F2's refresh errors) placed at
    the bottom above the FAB clearance, and `archiveWithUndo(summary, archived)` which emits
    `ChatIntent.SetSessionArchived` then shows the Undo Snackbar (`SnackbarDuration.Long`,
    `withDismissAction = true`); `ActionPerformed` emits the inverse intent.
  - `InboxSwipeRow(summary, index, count, onOpenChat, onPin, onArchive, modifier)`:
    - State: `remember(agentId, sessionId) { SwipeToDismissBoxState(Settled, SwipeToDismissBoxDefaults.positionalThreshold) }`
      — deliberately **not** `rememberSwipeToDismissBoxState` (rememberSaveable state of removed
      LazyColumn keys could bring an undone row back dismissed/invisible).
    - `LaunchedEffect(pinned, archived)` snaps the row back after Undo or a Room update.
    - `SwipeToDismissBox(state, enableDismissFromStartToEnd = !archived, onDismiss = …)` using the
      non-deprecated `onDismiss` path. The callback is `remember`ed (the component keys its
      dismissal effect on the lambda). StartToEnd → `onPin(!pinned)` then `state.reset()`;
      EndToStart → `onArchive(!archived)` and, in the row's own scope, a 500 ms check that resets
      the row if it is still present (e.g. the ViewModel refused the write during a gateway
      transition; if the row left the list its scope is already cancelled).
    - Background: `Surface(shape = ListItemDefaults.segmentedShapes(index, count).shape)` with
      `lerp(surfaceContainer, secondary/tertiaryContainer, state.progress)` and an icon
      (`contentDescription = null`) plus a visible `labelLarge` label.
    - Test tag `inbox-row-<agentId>:<sessionId>` on the `SwipeToDismissBox`. The Pin/Unpin and
      Archive/Unarchive `CustomAccessibilityAction`s are passed into `SummaryRow(customActions = …)`
      and set on the `SegmentedListItem`'s merged semantics. `SwipeToDismissBox`'s root (M3
      1.5.0-beta02 `Box(Modifier.anchoredDraggable(...))`) has no semantics of its own, so TalkBack
      never focuses it. Actions placed there would never show in the TalkBack actions menu.
  - `SummaryRow`: `stateDescription` adds ". Pinned" / ". Archived"; the menu labels, pills and
    "Conversation actions" moved to `strings.xml`; the Pin menu item is hidden for archived rows.
- Icons: `ic_unarchive.xml`, `ic_keep_off.xml` → `AwwalIcons.Unarchive`, `AwwalIcons.PushPinOff`.

### Data / API contract
No new intents, no gateway call, no migration: `ChatIntent.SetSessionPinned` /
`SetSessionArchived` → `ChatDao.setSessionPinned/Archived` (Room-only flags preserved across
Hermes sync).

## Official references relied on

- Swipe to dismiss — https://developer.android.com/develop/ui/compose/touch-input/user-interactions/swipe-to-dismiss
- Compose semantics (custom actions, `stateDescription`) — https://developer.android.com/develop/ui/compose/accessibility/semantics
- Snackbar (Undo after delete/archive) — https://developer.android.com/develop/ui/compose/components/snackbar
- MDC Snackbar guidance (one at a time, above bottom navigation/FAB) — https://github.com/material-components/material-components-android/blob/master/docs/components/Snackbar.md
- WCAG 2.2 SC 2.5.7 Dragging Movements — https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements.html
- Material 3 1.5.0-beta02 source `SwipeToDismissBox.kt` (constructor, `onDismiss`, `reset`, `snapTo`,
  `progress`, `dismissDirection`; `confirmValueChange` deprecated), `ListItemDefaults.kt` (`ListItemShapes.shape`)
- Material Symbols Rounded Android XML: https://raw.githubusercontent.com/google/material-design-icons/master/symbols/android/{unarchive,keep_off}/materialsymbolsrounded/*_24px.xml

## Configuration

None.

## Tests

- `ui/shell/InboxSwipeActionsTest.kt` (Robolectric Compose, SDK 36):
  `swipeLeftArchivesAndUndoRestores`, `swipeRightTogglesPinAndResets` (content back at its
  original left edge), `archivedFilterDisablesPinSwipe`, `customActionsExposePinAndArchive`
  (reads the actions from the merged clickable list item inside the row, the node TalkBack
  focuses, not from the wrapper: `["Unpin","Archive"]` for pinned `s1`; invoking Archive emits
  the intent and shows the Snackbar), `secondArchiveReplacesFirstSnackbar` (one "Undo" node).
- Screenshots: `home-archive-undo-light`, `home-swipe-archive-dark` (mid-swipe background).
- Existing `HomeInboxPresentationTest` and `InboxModelsTest` stay green.

## Manual verification (real device)

1. Home: swipe a chat right past the threshold — a haptic tick, "Pin" background; release → the
   Pinned pill appears. Swipe right again → Unpin.
2. Swipe left → the row animates out, "Chat archived · Undo" appears above the FAB; tap Undo → the
   row animates back.
3. Archived filter: swipe left → "Chat moved to inbox"; swiping right does nothing.
4. TalkBack: focus a row, open the actions menu (three-finger tap or the TalkBack menu) →
   Pin/Unpin and Archive/Unarchive are listed and work.
5. RTL locale: directions mirror automatically.

## Known limitations / descoped

- Swipe to delete (deletion is irreversible for remote Hermes sessions; stays in the menu).
- User-configurable swipe actions.
- On-device TalkBack verification (no emulator here); semantics are asserted in Robolectric.
- If the screen leaves composition while the Snackbar is visible, Undo is no longer offered (the
  archive is persisted and can be undone from the Archived filter).

## Deviations from the spec

- The custom actions sit on the list item inside the swipe box (the focusable merged node), not
  on the `SwipeToDismissBox` modifier as the first implementation had them.

- The swipe guide's `confirmValueChange` is deprecated in 1.5.0-beta02, so `onDismiss` +
  `state.reset()` is used (as the spec prescribes).
- The haptic is driven by `snapshotFlow { state.targetValue }` rather than a keyed
  `LaunchedEffect`, so it fires exactly once per crossing.
- The overflow menu hides "Pin" for archived rows, matching the disabled swipe direction and the
  custom actions.

## Shared docs to update

- `android-client-shell/README.md` "Current UI": swipe actions with Undo and accessibility actions on Home.
- `docs/OFFICIAL_DOCUMENTATION.md`: swipe-to-dismiss guide, Compose semantics guide, WCAG 2.2 SC 2.5.7.
