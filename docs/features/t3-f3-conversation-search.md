# T3-F3 — In-conversation search (Android)

Track: T3 chat timeline rendering, editing and search. Component: `android-client-shell/`.

## What it does (user-facing)

1. **Entry point.** The Chat top app bar has a Search button ("Search in conversation", with tooltip) before
   "Chat options". It is hidden when the chat has no bubbles or no agent is selected.
2. **Search mode.** The top bar becomes a Material 3 `AppBarWithSearch` with a back arrow ("Close search"). The
   search bar expands at once and the keyboard opens: a full-screen contained search view on phones, a docked
   drop-down (with gap) from medium window width up.
3. **Results.** After typing settles (150 ms), a header reads "7 matches in 4 messages", "No matches" or
   "999+ matches", followed by one row per message, **newest first**: author ("You" or the agent name), up to two
   lines of snippet around the first match with all matches highlighted, the time, and "3 matches" when a message
   has more than one. Matching is case-insensitive and locale-aware, over the **rendered** text (Markdown markers
   are not matched; link text and code blocks are). User and agent bubbles are searched; command chips, cards,
   run activity and a still-streaming reply are not. With an empty query the header says "Search messages in this
   conversation". If Hermes reports more messages than are stored on the phone, "Searching messages on this
   device" is shown.
4. **Find mode.** Selecting a row collapses the bar. The bar keeps the query and shows "3 of 7" plus
   Previous / Next match buttons. The timeline scrolls to that bubble (auto-follow of new messages is paused while
   searching). Every match in the conversation is highlighted (tertiary container); the current one uses the
   tertiary colour **plus underline and bold**. Previous/Next wrap around. Tapping the field reopens the results;
   the keyboard Search action jumps to the newest match.
5. **Exit.** The back arrow, or system Back while collapsed, clears the query and highlights and restores the
   normal header. Back while expanded collapses first (handled by the official expanded search bar, including
   predictive back). The scroll position is kept; "Return to latest" stays available.
6. **Live updates.** New messages re-run the search; the current match is kept by key (bubble, block, offset), or
   moved to the first match in the same bubble, or clamped.
7. Switching conversation closes search. Edit mode (T3-F2) and search can be open together; Back cancels the edit
   first.

## How it works

| Piece | File |
| --- | --- |
| Pure search (`SearchMatchKey`, `SearchMatch`, `MessageSearchHit`, `ConversationSearchResult`, `searchConversation`, `ConversationSearchIndex` LRU, `findAll`, `snippetAround`, `highlightsFor`, `blockHighlights`, `nextMatchIndex`, `reconcileCurrentMatch`, `chatTimelineLazyIndex`) | `ui/chat/ConversationSearch.kt` |
| Search top bar (`AppBarWithSearch`, `ExpandedFullScreenContainedSearchBar` / `ExpandedDockedSearchBarWithGap`, `SearchBarDefaults.InputField`, results list) | `ui/chat/ChatSearchTopBar.kt` |
| Search button | `ui/chat/ChatHeader.kt` (`onSearchClick`) |
| State, debounce, navigation, Back, auto-follow pause | `ui/chat/ChatShell.kt` (`searchEnabled`, `searchCoversPartialHistory`) |
| Highlights to bubbles | `ui/chat/ChatTimeline.kt` (`searchHighlights`), `ui/chat/ChatBubble.kt` (`highlights`, "Current search match, …" state description), `ui/chat/ChatMarkdownText.kt` (`addStyle` per block and on code blocks) |
| Wiring | `ui/chat/ChatIntegrationRoute.kt` |
| Strings / plurals | `res/values/strings.xml` (`search_*`, `plurals/search_matches`, `plurals/search_messages`) |
| Tags | `ChatTestTags.SearchAction`, `SearchBar`, `SearchResults`, `SearchMatchCount`, `SearchPrevious`, `SearchNext`, `SearchDocked`, `SearchFullScreen` |

- Block texts come from T3-F1 (`parseMessageBlocks` → `visibleText()`), memoised per bubble id + text hash in a
  256-entry LRU. Search runs in `withContext(Dispatchers.Default)` from a `LaunchedEffect` collecting
  `snapshotFlow { query to timeline items }.debounce(150)`.
- Case folding: each code point of both the text and the query is lower-cased with the current locale and offsets
  are mapped back, so length-changing mappings (for example `İ` outside Turkish) keep correct ranges.
- `matches` are in timeline order (so Next moves down); `hits` are newest first; selecting a hit makes its first
  match current. At most 999 matches are collected.
- `chatTimelineLazyIndex` adds the always-present connection-banner slot (key `connection-banner`) and accounts
  for the run-activity row inserted by `withRunActivity`; history is not rendered with the no-agent placeholder.
- The search bar state is `rememberContainedSearchBarState()` (compact) or `rememberSearchBarWithGapState()`
  (`currentWindowAdaptiveInfoV2().windowSizeClass.isWidthAtLeastBreakpoint(WIDTH_DP_MEDIUM_LOWER_BOUND)`); colours
  follow the official samples (`SearchBarDefaults.containedColors(state)` with
  `appBarWithSearchColors(...).searchBarColors.inputFieldColors`). Expansion is read through the public
  `SearchBarState.currentValue`.
- No ViewModel, intent, persistence or network changes. Queries are never sent, logged or persisted (only the
  saved-instance-state bundle holds the field text, cleared on exit and on session change).

## Accessibility

- The header count and the collapsed "n of m" label are polite live regions updated only after the debounce or on
  explicit navigation.
- Previous/Next are 48 dp `IconButton`s with descriptions, disabled when there is at most one match.
- The results list has `collectionInfo`; each row is a `ListItem` with the description
  "<author>, <time>, <snippet>, <n matches>".
- Traversal: the results container is a traversal group and the input field has `traversalIndex = -1f`.
- The placeholder is cleared from semantics (as in the official sample).
- At large font scales the "n of m" label is `maxLines = 1` with clip; if it overflows it is hidden visually and its
  text moves into the input field's `stateDescription`.
- Highlights use container/on-container pairs; the current match adds underline and bold, and its bubble's state
  description starts with "Current search match".

## Official references

- https://developer.android.com/develop/ui/compose/components/search-bar — `SearchBar` / `InputField`, results in
  the content slot, traversal semantics.
- https://developer.android.com/reference/kotlin/androidx/compose/material3/AppBarWithSearch.composable —
  `AppBarWithSearch` as the Scaffold top bar with `ExpandedFullScreenContainedSearchBar` /
  `ExpandedDockedSearchBarWithGap`; verified against the local `material3/SearchBar.kt` 1.5.0-beta02 sources
  (`rememberContainedSearchBarState`, `rememberSearchBarWithGapState`, `containedColors`, `appBarWithSearchColors`,
  `animateToExpanded/Collapsed`, `currentValue`).
- https://developer.android.com/develop/ui/compose/accessibility/semantics — `liveRegion`, `collectionInfo`,
  `isTraversalGroup`, `traversalIndex`.
- https://developer.android.com/develop/ui/compose/components (Lists `ListItem`, Icon buttons, Tooltips).

## Configuration

None.

## Tests

- `src/test/java/com/universal/messenger/ui/chat/ConversationSearchTest.kt` (JVM): case-insensitivity and the
  Turkish `İ` check, multiple matches per block and across blocks, Markdown markers vs link text/URL/code,
  ordering of matches and hits, the cap, blank queries, `nextMatchIndex` wrap, `reconcileCurrentMatch` after
  insertion/change/removal, `chatTimelineLazyIndex` with the placeholder and a run-activity row, snippet windows at
  boundaries, highlight grouping and the current flag.
- `src/test/java/com/universal/messenger/ui/chat/ChatSearchUiTest.kt` (Robolectric, native graphics): the search
  action focuses the field (full-screen variant), "3 matches in 2 messages" with a polite live region after the
  debounce, selecting a result collapses to "1 of 3" and scrolls (`firstVisibleItemIndex == 1`), Next → "2 of 3",
  Previous twice → "3 of 3", Back exits and restores the header without finishing the activity, a no-match query
  disables Previous/Next, `w840dp` uses the docked bar.
- Screenshots (`ChatTimelineFeaturesScreenshotTest`): `chat-search-results-light`, `chat-search-results-dark`
  (dialog window, best effort, plus `-window`), `chat-search-find-light` (gating: collapsed bar with highlights),
  `chat-search-fontscale2`.

## Manual verification (device)

1. Open a long chat, tap Search, type a word that appears several times: count and highlighted snippets appear.
2. Tap the oldest result: the bar collapses to "1 of n", the timeline jumps to the bubble, all matches are
   highlighted and the current one is underlined/bold. Use Next/Previous past the ends to confirm wrapping.
3. Press Back: search closes, the header returns and the chat stays at that position.
4. Turn on TalkBack: the count is announced once per settled query; Previous/Next announce "n of m".
5. Rotate or use a tablet/unfolded device: medium width shows the docked drop-down; the query persists.
6. Set font size to 200%: the bar stays usable; if "n of m" does not fit, TalkBack still reads it on the field.
7. Use airplane mode: search still works (local only).

## Known limitations / descoped

- Only messages stored on the phone are searched (no server-side Hermes search).
- A reply that is still streaming is not searched until it is saved.
- Matching uses per-code-point lower-casing (no Unicode normalisation or diacritic folding).
- List items in one Markdown list are separate paragraphs without a separator character, so a query can match
  across the end of one item and the start of the next (see T3-F1).

## Deviations from the spec

- `ChatTimeline` takes `searchHighlights: Map<String, BlockHighlights>` (precomputed with the current-match flag)
  instead of a `(itemId) -> Map<Int, List<IntRange>>` function plus `currentMatch`; `highlightsFor` is still
  provided and tested.
- `reconcileCurrentMatch` takes an optional `previousIndex` to implement "clamp" when the bubble disappeared.
- `chatTimelineLazyIndex` returns null with the no-agent placeholder because history is not rendered then.
- Added `ChatTestTags.SearchDocked` / `SearchFullScreen` for the window-size assertion.
- `searchConversation` takes the "You"/assistant labels as parameters so they come from `strings.xml`.

## Review fixes (hardening)

- **The current match survives recreation.** `currentMatchIndex` and `currentMatchKey` are `rememberSaveable`
  (`SearchMatchKeySaver` saves `itemId`, `blockIndex` and `start`). A window-size-class change, such as rotating
  to landscape, a fold or multi-window, recreates the activity, and the search effect reconciles the saved key
  against the fresh result. This meets the spec's edge case "the query and current match persist".
- **200% font scale.** From font scale 1.5 the collapsed find bar gives the query the room: the visible "n of m"
  label moves into the field's `stateDescription` and is announced through a polite live region. The clear
  button appears only while the bar is expanded. Previous/Next stay. Before, the field showed only about 4
  characters (`chat-search-fontscale2.png`); now the whole query is visible.

Tests (`ChatSearchUiTest`): `currentMatchSurvivesActivityRecreation` (`StateRestorationTester`),
`searchMatchKeySaverRoundTrips`, `largeFontMovesThePositionIntoTheFieldState`. Render:
`chat-search-fontscale2.png`.

## Shared docs to update

- `docs/OFFICIAL_DOCUMENTATION.md`: the `AppBarWithSearch` reference.
- `android-client-shell/README.md`: chat bullet "In-conversation search with find navigation".
- `agents.md` "Current Mobile Surface" line (see T3-F1 doc).
