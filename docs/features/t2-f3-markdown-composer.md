# T2-F3 — State-based composer with Markdown formatting toolbar (Android)

Track: T2 composer and voice. Component: `android-client-shell/`.

## What it does (user-facing)

- The chat composer looks and behaves as before (same pill, `+` commands, send/stop, T6 send
  cooldown), but it is now the official **state-based** `TextField(state = …)`.
- While the composer has focus and is enabled, a Material 3 Expressive **horizontal floating
  toolbar** appears directly above the field (inside the 720 dp readable width) with:
  **Bold**, **Italic**, **Inline code** (toggle buttons) and **Bulleted list**, **Insert link**
  (icon buttons). It hides when the field loses focus or the composer is disabled. (T2-F1 also
  hides it while dictating.)
- Bold / Italic / Code: with no selection they insert the paired markers with the caret between
  them (`**|**`); with a selection they wrap it and keep the selection on the inner text. When the
  selection is already wrapped, the toggle shows **checked** ("Applied") and tapping unwraps.
- Bulleted list toggles a `- ` prefix on every non-blank line the selection touches (all
  prefixed → removed).
- Insert link opens a dialog with "Link text" (prefilled with the selection) and "URL". Insert is
  enabled only for valid `http`/`https` URLs; other input shows "Enter an http or https link".
  The result is `[text](url)` (or `[text](<url>)` when the URL contains spaces or parentheses).
  Cancel or Insert returns focus to the composer.
- The message is sent as plain CommonMark text. Bubble rendering is unchanged by this feature.
- Max length (12 000), per-agent/session drafts, slash-command detection, completion menu and
  shared-text prefill work as before.

## How it works

| Piece | File |
| --- | --- |
| Hoisted `TextFieldState` + ViewModel draft sync | `ui/input/ComposerTextState.kt` (`rememberComposerTextFieldState`, `ComposerEchoTracker`, `ComposerMaxLength`) |
| Pure CommonMark editing functions | `ui/input/MarkdownFormatting.kt` (`toggleInline`, `isInlineActive`, `toggleBulletList`, `isBulletListActive`, `insertLink`, `markdownLink`, `isValidLinkUrl`, `TextFieldState.applyMarkdownEdit`) |
| Toolbar + link dialog | `ui/input/ComposerFormattingToolbar.kt` (`ComposerFormattingToolbar`, `InsertLinkDialog`) |
| Composer | `ui/input/HermesInputBar.kt` (new `textFieldState` parameter) |
| Threading | `ui/chat/ChatInputAnchor.kt` (`textFieldState`), `ui/chat/ChatShell.kt` (`composerTextFieldState`), `ui/chat/ChatIntegrationRoute.kt` (owns `composerState`) |
| Icons | `res/drawable/ic_format_bold.xml`, `ic_format_italic.xml`, `ic_code.xml`, `ic_format_list_bulleted.xml` (Material Symbols Rounded), `AwwalIcons.FormatBold/FormatItalic/Code/FormatListBulleted` |
| Test tags | `ChatTestTags.FormattingToolbar = "chat_formatting_toolbar"`, `ChatTestTags.ComposerField = "chat_composer_field"` |

### Draft sync (Conforming approach)

`ChatIntegrationRoute` creates
`rememberComposerTextFieldState(activeDraftKey, uiState.composerDrafts[activeDraftKey], updateActiveDraft, inboundReady = uiState.composerDraftsLoaded)`:

- `rememberSaveable(draftKey, saver = TextFieldState.Saver)` creates one buffer per
  agent/session draft (text + selection survive configuration change and process death).
- **Outbound:** `snapshotFlow { state.text.toString() }.drop(1).collectLatest { … }`
  → `ChatIntent.UpdateComposerDraft`. The ViewModel contract is unchanged. A value the composer
  just applied from the ViewModel (inbound) is skipped: the first emission after an inbound
  `setTextAndPlaceCursorAtEnd` is compared with it and never published back.
- **Inbound:** when the `text` argument changes (shared text, a draft restored from DataStore, an
  external clear), the field is updated with `setTextAndPlaceCursorAtEnd`, unless the value echoes
  something the composer published. Echoes are tracked in a small bounded FIFO
  (`ComposerEchoTracker`), so a lagging ViewModel value never overwrites newer typing.
- **Restore gate:** `ChatUiState.composerDraftsLoaded` is false from `ChatViewModel` init until
  `ComposerDraftStore.drafts` first emits (or fails). While it is false, inbound values are
  ignored. When a buffer was *restored* by the saver (not freshly created) and is non-empty, the
  first reconciliation after the drafts load publishes the restored buffer instead of overwriting
  it with the ViewModel value, which may be older or empty.
- **Persistence gate:** `ChatViewModel.updateComposerDraft` debounces 250 ms, then waits for
  `composerDraftsLoaded` and saves the *current* draft map. `ComposerDraftStore.save` replaces
  the whole map, so an earlier save would erase every other conversation's persisted draft.
  `ComposerDraftStore` now implements a small `ComposerDraftPersistence` interface, which is the
  seam the ViewModel test fakes.

`HermesInputBar` keeps its `text`/`onTextChange` parameters: when no `textFieldState` is passed it
creates one with the same helper, so existing callers and tests keep working.

Inside the composer:

- `TextField(state, inputTransformation = InputTransformation.maxLength(12_000), lineLimits =
  TextFieldLineLimits.MultiLine(1, 4), keyboardOptions = KeyboardOptions(capitalization =
  Sentences, imeAction = Default))`.
- Send calls `textFieldState.clearText()`; command pick uses `setTextAndPlaceCursorAtEnd`;
  completion insert uses `edit { replace(replaceAt, length, completion) }` (clamped to the cap).
- Slash-command auto-select runs from `snapshotFlow` on the buffer.
- Toolbar edits run as one `TextFieldState.edit { replace(0, length, new); selection = … }`
  transaction (one undo step). Programmatic edits bypass `InputTransformation`, so the pure
  functions enforce the 12 000 cap themselves (over-cap edits are no-ops).
- Toolbar enter/exit uses `MaterialTheme.motionScheme.fastSpatialSpec()` (size) and
  `fastEffectsSpec()` (alpha); no literal durations.

### Output syntax (CommonMark 0.31.2)

`**bold**`, `*italic*`, `` `code` `` (content with backticks: `` `` a`b `` ``, a longer fence
with one padding space each side), `- item` lines, `[label](https://…)` /
`[label](<https://a b>)`. Link labels escape `[`, `]` and `\`. Only absolute `http`/`https` URLs
with a host are accepted (`java.net.URI` parse, scheme check); `javascript:`, `file:`,
`content:`, `intent:`, `ftp:` are rejected.

No network, Gateway, Room or DataStore contract changes.

## Official references

- https://developer.android.com/develop/ui/compose/text/user-input — state-based `TextField(state)`,
  `TextFieldLineLimits.MultiLine`, `InputTransformation.maxLength`, `edit {}`,
  `setTextAndPlaceCursorAtEnd`, `clearText`.
- https://developer.android.com/develop/ui/compose/text/migrate-state-based — Markdown `**` wrap
  recipe ("Updating the state (complex)"), Conforming ViewModel approach with `snapshotFlow`,
  `TextFieldState.Saver`.
- https://developer.android.com/reference/kotlin/androidx/compose/material3/HorizontalFloatingToolbar.composable
  and https://raw.githubusercontent.com/material-components/material-components-android/master/docs/components/FloatingToolbar.md
  (formatting toolbar example, content descriptions on every action).
- https://developer.android.com/develop/ui/compose/components/icon-button — toggle icon buttons.
- https://developer.android.com/develop/ui/compose/accessibility/semantics — `stateDescription`.
- https://spec.commonmark.org/0.31.2/ — emphasis, code spans, bullet list markers, links.
- Material 3 1.5.0-beta02 sources: `TextField(state: TextFieldState, …)`, `HorizontalFloatingToolbar`,
  `IconToggleButton(checked, onCheckedChange, shapes, …)`, `IconButtonDefaults.toggleableShapes()`.

## Configuration

None. The toolbar is always available when the composer is focused and enabled.

## Accessibility

- Every action has a content description ("Bold", "Italic", "Inline code", "Bulleted list",
  "Insert link") and a tooltip (`AwwalTooltip`).
- Toggle buttons expose `stateDescription` "Applied" / "Not applied".
- Default 48 dp touch targets (`minimumInteractiveComponentSize`).
- The toolbar sits above the field, so its actions precede the field in traversal order
  (asserted by bounds in `HermesInputBarFormattingTest`).
- `HorizontalFloatingToolbar` stays expanded while touch exploration (TalkBack) is on.
- The link dialog is an `AlertDialog`; the URL error uses `isError` + `supportingText`.
- 200 % font scale at 320 dp width renders without overflow (screenshot below).

## Tests

- `src/test/java/com/universal/messenger/ui/input/MarkdownFormattingTest.kt` (15): empty-selection
  insert, wrap, unwrap, italic vs strong (`***x***`), code fence with embedded backtick, bullet
  toggle on/off with selection mapping, caret bullet, link `<>` destinations, label escaping,
  rejected schemes, no-op at max length, reversed selections.
- `src/test/java/com/universal/messenger/ui/input/ComposerTextStateTest.kt` (8, Robolectric):
  typing reaches `onTextChange`; external text updates the field and is *not* published back;
  lagging echoes do not overwrite newer typing; send clears and publishes `""`; `/help`
  auto-selects the command chip; a hoisted state is used when provided;
  `restoredBufferIsKeptAndNotPublishedUntilDraftsLoad` (`StateRestorationTester`: "hello" is
  restored while the ViewModel draft is `""` and not loaded. Text and selection are kept, nothing
  is published, and once loaded "hello" is published); `freshBufferAppliesDraftOnceLoaded`.
- `src/test/java/com/universal/messenger/viewmodel/ComposerDraftPersistenceViewModelTest.kt` (2):
  a publish before DataStore emits saves nothing; once the drafts load, the merged map is saved,
  and other conversations' drafts are never erased (including an early empty publish).
- `src/test/java/com/universal/messenger/ui/input/HermesInputBarFormattingTest.kt` (5, Robolectric):
  toolbar hidden until focused and ordered above the field; hidden when disabled; Bold wraps
  `performTextInputSelection(TextRange(5,10))` and `stateDescription` flips; bullets; link dialog
  validation (`ftp://x` keeps Insert disabled) and insertion.
- `src/test/java/com/universal/messenger/screenshots/ComposerScreenshotTest.kt`: renders
  `composer-formatting-light`, `composer-formatting-dark`, `composer-formatting-w320-font200`
  into `build/outputs/renders/`.
- Existing `MessageComposerChromeTest`, `SlashCommandResolutionTest`, `SendCooldownNoticeTest`
  and ViewModel draft tests pass unchanged.

Run: `./gradlew testDebugUnitTest lintDebug assembleDebug compileDebugAndroidTestKotlin`.

## Manual verification (device)

1. Open a chat, tap the composer: the floating formatting toolbar appears above it.
2. Type `Ship today`, select `today`, tap Bold → `Ship **today**`, Bold shows checked; tap again → unwrapped.
3. Caret only, tap Italic → `*|*` (caret between the markers); tap Code → `` `|` ``.
4. Select two lines, tap Bulleted list → both prefixed `- `; tap again → removed.
5. Select a word, tap Insert link, type `ftp://x` (error, Insert disabled), then
   `https://example.com` → `[word](https://example.com)`; focus returns to the composer.
6. Switch conversations and back: each draft is restored. Kill the app process from the recents
   screen and reopen: the draft is restored from DataStore.
7. Share text into Awwal from another app: it lands in the composer.
8. TalkBack: toolbar stays visible, each toggle announces "Bold, Applied/Not applied".
9. Settings → Display size and text → largest font: toolbar still fits at narrow widths.

## Known limitations / descoped

- No live styled preview of Markdown inside the field (`OutputTransformation`/`addStyle`).
- Bubbles still render plain text + fenced code (message-rendering track).
- Ordered lists, headings, block quotes and tables are not offered.
- Inline toggles detect delimiters immediately around the selection only (a caret inside
  `**word**` is not "checked").

## Deviations from the spec

- Inbound sync uses a bounded FIFO of published values (`ComposerEchoTracker`) instead of a
  single `lastPublished` value. Same official API (`setTextAndPlaceCursorAtEnd`), but it also
  handles a ViewModel that lags more than one keystroke behind.
- Toggle buttons use `IconButtonDefaults.iconToggleButtonColors(checkedContainerColor =
  secondaryContainer, checkedContentColor = onSecondaryContainer)` instead of the vibrant
  default. The vibrant default has a transparent checked container, so "checked" was only a
  colour change inside the standard toolbar. All colours still come from `MaterialTheme`.
- `ChatShell`'s new parameter is named `composerTextFieldState` (ChatShell already has several
  `composer*` parameters). `ChatInputAnchor` uses `textFieldState` as specified.
- The 200 % font-scale screenshot uses `DeviceConfigurationOverride.FontScale(2f)` with
  `@Config(qualifiers = "w320dp-h640dp-xxhdpi")`.
- Link destinations also use the `<…>` form when they contain parentheses, which CommonMark
  would otherwise treat as delimiters.
- Review fix: process-death restore. The spec's "TextFieldState.Saver restores text+selection"
  did not hold on its own: the new ViewModel's draft map is empty until DataStore emits, and the
  inbound sync would overwrite the restored buffer with `""`, then persist an empty map.
  `composerDraftsLoaded` and the restored-buffer rule above implement the spec's intent. Inbound
  writes are no longer re-published, so the spec test "an inbound write must not re-invoke
  onTextChange" now holds literally.

## Shared docs to update

- `docs/OFFICIAL_DOCUMENTATION.md`: add the state-based text, migration, HorizontalFloatingToolbar,
  MDC FloatingToolbar and CommonMark 0.31.2 links.
- `android-client-shell/README.md`: mention the state-based composer and Markdown toolbar under
  Current UI.
- `agents.md` "Current Mobile Surface": "Chat supports … Markdown formatting toolbar".
