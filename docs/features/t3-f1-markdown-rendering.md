# T3-F1 — Rich message rendering (Markdown subset) for agent replies (Android)

Track: T3 chat timeline rendering, editing and search. Component: `android-client-shell/`.

## What it does (user-facing)

- Agent replies render a CommonMark subset instead of showing Markdown markers literally:
  ATX headings (`#`–`######`), **strong** (`**`/`__`), *emphasis* (`*`/`_`), GFM `~~strike~~`,
  `inline code`, bullet lists (`-`, `+`, `*`, up to 3 nesting levels), ordered lists (`1.` / `1)`,
  start number kept), block quotes (`>`), thematic breaks (`---`, `***`, `___`), inline links
  `[text](https://… "title")`, autolinks `<https://…>` / `<me@example.com>`, bare `http(s)://` URLs and
  backslash escapes.
- Fenced code blocks are unchanged: language label (or "CODE"), "Copy code" once closed,
  horizontal scroll, "Streaming code" while the fence is still open.
- User bubbles stay **plain text** (users type literal asterisks); only bare `http(s)://` URLs become
  links.
- Raw HTML is never interpreted (shown literally). Images (`![alt](url)`) show only their alt text and
  nothing is fetched.
- Text stays selectable. Tapping a link opens it in the browser through `LocalUriHandler`; if nothing can
  open it, the chat snackbar shows "Couldn't open link". Long-press still opens the message menu.
- While streaming, the same renderer runs on the partial text (memoised per text value); unclosed
  delimiters such as `**bol` stay literal until they close. Streaming text above 20,000 characters falls
  back to plain `Text` until it completes.
- Soft line breaks inside a paragraph stay line breaks (chat-style deviation from CommonMark, which joins
  them).

## How it works

| Piece | File |
| --- | --- |
| Pure Kotlin parser (`MdBlock`, `MdInline`, `MdListItem`, `parseChatMarkdown`, `parsePlainWithAutolinks`, `safeLinkUrl`, `visibleText`, `readableText`) | `ui/chat/ChatMarkdown.kt` |
| Compose renderer (`MarkdownMessageBody`, `MdBlock.toAnnotatedString`, `MarkdownStyles`, `rememberMarkdownStyles`/`markdownStyles`, `MarkdownCodeBlock`, `HighlightRange`, `BlockHighlights`) | `ui/chat/ChatMarkdownText.kt` |
| Bubble integration (`MessageTextBody` → `MarkdownMessageBody`, `parseMessageBlocks`, streaming guard, `highlights` and `onLinkOpenFailed` params) | `ui/chat/ChatBubble.kt` |
| Link failure snackbar | `ui/chat/ChatTimeline.kt` / `ui/chat/ChatShell.kt` (`onLinkOpenFailed`) |
| Strings | `res/values/strings.xml` (`chat_code_block_label`, `chat_copy_code`, `chat_streaming_code`, `chat_streaming`, `chat_link_open_failed`) |

### Parser

- CRLF/CR are normalised to LF, then `splitFencedCodeBlocks` (unchanged, still used by
  `ChatBubbleLayoutTest`) splits fenced code from plain segments. Plain segments are parsed line by line:
  thematic break (checked before list markers, so `- - -` is a break), ATX heading (needs a space after the
  hashes, so `#hashtag` stays text), block quote (consecutive `>` lines; deeper `>` is flattened into one
  level), list (bullet `-+*`, ordered 1–9 digits + `.`/`)`; ordered lists interrupt a paragraph only when
  they start at 1, as in CommonMark §5.3), otherwise paragraph lines.
- List items use the CommonMark content column for continuation and nesting. A 4th nesting level is
  clamped: its items are lifted into the 3rd-level list. Headings/quotes/code inside an item are
  flattened to paragraphs (bold heading text, quote text, code span).
- Inlines: backslash escapes, code spans (equal-length backtick runs, no parsing inside), autolinks
  (scheme 2–32 chars, plus email), images (alt text only), inline links (balanced parentheses, `<…>`
  destinations, `"…"`/`'…'`/`(…)` titles), bare `http(s)://` URLs (GFM extended-autolink trailing
  punctuation and unbalanced `)`/`]` trimming), then the CommonMark delimiter-run algorithm for `*`/`_`
  (left/right-flanking, `_` not intraword, rule of 3) and `~~` strikethrough.
- The parser is total: malformed constructs become literal text, nothing throws.
- `safeLinkUrl` accepts only `http`/`https` (with `//`) and `mailto`, case-insensitive after trimming.
  Any other scheme (`javascript:`, `intent:`, `file:`, `content:`, `data:`, custom) renders the link text
  without a link annotation.

### Renderer (M3 roles only)

| Element | Rendering |
| --- | --- |
| Paragraph / list | `Text(AnnotatedString)`, `bodyLarge` with `LineBreak.Paragraph` |
| Heading | level 1 `titleLarge`, 2 `titleMedium`, 3–6 `titleSmall`, `FontWeight.SemiBold`, `Modifier.semantics { heading() }` |
| Strong / emphasis / strike | `SpanStyle(fontWeight = Bold)` / `SpanStyle(fontStyle = Italic)` / `SpanStyle(textDecoration = LineThrough)` |
| Inline code | `SpanStyle(fontFamily = Monospace, background = surfaceContainerHighest, color = onSurface)` |
| Link | `withLink(LinkAnnotation.Url(url, TextLinkStyles(style = underline + primary/onPrimaryContainer, focused/pressed = secondaryContainer background), listener))` |
| Bullet list | `withBulletList(indentation = Bullet.DefaultIndentation) { withBulletListItem { … } }`, nested for child lists |
| Ordered list | `ParagraphStyle(textIndent = TextIndent(firstLine, restLine = hanging))` + `"n. "` prefix (`n = start + index`); hanging indent `0.5.em` per prefix character, so it scales with font size |
| Quote | `Row(Modifier.height(IntrinsicSize.Min)) { VerticalDivider(4.dp, outlineVariant); Column { children } }`, text `onSurfaceVariant` (agent) / `onPrimaryContainer` (user) |
| Thematic break | `HorizontalDivider(color = outlineVariant)` |
| Code | `MarkdownCodeBlock` (the former `CodeBlock`, moved from `ChatBubble.kt`) |
| Block spacing | `LocalAwwalTokens.current.spacing.sm` |

The link listener calls `LocalUriHandler.current.openUri(url)` inside `runCatching` and reports failures
through `onLinkOpenFailed`.

### `visibleText` invariant (used by T3-F3 search)

`MdBlock.visibleText()` returns exactly `toAnnotatedString(...).text` for every block. List items are
separate `ParagraphStyle` paragraphs inside one `AnnotatedString`: Compose starts a new paragraph at each
paragraph-style boundary, and a trailing `\n` inside a paragraph adds an empty line (verified with a
Robolectric layout probe), so list items are joined with **no** separator character. Quote children are
separate texts joined with a virtual `\n` that the renderer accounts for when shifting highlight ranges.
`readableText()` gives a human-readable variant (items separated by newlines) for snippets.

No persistence, network or gateway changes.

## Official references

- https://developer.android.com/develop/ui/compose/text/style-text — `buildAnnotatedString`, `withStyle(SpanStyle)`.
- https://developer.android.com/develop/ui/compose/text/style-paragraph — `ParagraphStyle`, `TextIndent`, `LineBreak.Paragraph`.
- https://developer.android.com/develop/ui/compose/text/user-interactions — `SelectionContainer`, `LinkAnnotation.Url`, `TextLinkStyles`, `withLink`, `LocalUriHandler.openUri`.
- https://developer.android.com/reference/kotlin/androidx/compose/ui/text/AnnotatedString.Builder — `withBulletList`, `withBulletListItem`; `UrlAnnotation` is deprecated in favour of `LinkAnnotation`.
- https://developer.android.com/develop/ui/compose/accessibility/semantics — `heading()`.
- https://spec.commonmark.org/0.31.2/ — §2.4, §4.1, §4.2, §5.1, §5.2, §6.1, §6.2, §6.3, §6.5, §4.6/§6.6.
- https://developer.android.com/develop/ui/compose/components — `HorizontalDivider` / `VerticalDivider`.

## Configuration

None. Agent bubbles always render Markdown; user bubbles always render plain text with links.

## Tests

- `src/test/java/com/universal/messenger/ui/chat/ChatMarkdownParserTest.kt` (JVM): headings 1–6 and
  `#hashtag`, nested strong-in-emphasis, intraword `_`/`*`, strike, code spans with backticks, links with
  titles, autolinks, bare URLs with trailing punctuation, `javascript:` and other unsafe schemes, images,
  ordered start `3.` and `2)`, 3-level nesting + clamped 4th level, quote with a list and flattened nested
  quote, thematic break vs `- - -`, escapes, raw HTML, unclosed `**bol`, CRLF, fenced code reuse, the
  acceptance sample, user plain text, totality over a corpus.
- `src/test/java/com/universal/messenger/ui/chat/ChatMarkdownAnnotatedStringTest.kt` (Robolectric):
  `getLinkAnnotations` returns the `LinkAnnotation.Url`, unsafe links have none, bold/italic/monospace
  span ranges, highlight spans, `visibleText() == AnnotatedString.text` over a corpus, `isHeading()` node.
- `src/test/java/com/universal/messenger/ui/chat/MarkdownLinkInteractionTest.kt` (Robolectric): a click
  at the link offset (via `SemanticsActions.GetTextLayoutResult`) calls a fake `UriHandler.openUri`; a
  throwing handler reports `onLinkOpenFailed` instead of crashing.
- `ChatBubbleLayoutTest.kt` fenced-code tests stay green.
- Screenshots (`ChatTimelineFeaturesScreenshotTest`): `chat-markdown-light`, `chat-markdown-dark`,
  `chat-markdown-fontscale2` in `build/outputs/renders/`.

## Manual verification (device)

1. Pair a gateway, open a Hermes chat and ask: "Reply with a heading, a numbered list with a nested
   bullet list, a quote, a link to https://developer.android.com and a bash code block."
2. Check: no `#`, `**` or backticks visible; heading reads as a heading with TalkBack heading navigation
   (swipe up/down to "Headings"); link is underlined; tapping it opens the browser.
3. Long-press the reply: the message menu opens; long-press-drag selects text.
4. Send yourself `**not bold** https://example.com` — your bubble shows the asterisks and a link.
5. Set font size to the maximum (200%): lists keep hanging indents and nothing clips.
6. Toggle dark theme: link, code span and quote colours stay readable.

## Known limitations / descoped

- Tables, images, footnotes, task lists, setext headings, reference-style links, HTML rendering,
  `www.` autolinks and syntax highlighting are not supported (rendered as plain text).
- Fenced code inside a list item splits the list (fences are split before block parsing).
- Lazy continuation lines end a block quote.
- TalkBack link navigation on a physical device is not verified here (relies on `LinkAnnotation`).
- Selecting across list items copies the items without a separator (Compose paragraph semantics).

## Deviations from the spec

- `HighlightRange(start, end, isCurrent)` / `BlockHighlights = Map<Int, List<HighlightRange>>` are public
  because `ChatBubble` is a public composable.
- List items in one `AnnotatedString` are not separated by `\n` (see the invariant section); the spec did
  not fix the separator, and a `\n` would add an empty line in Compose.
- Added `readableText()` and `markdownStyles(colorScheme, typography, …)` (non-composable builder used by
  `rememberMarkdownStyles` and by tests).
- Strings that `ChatBubble` previously hard-coded for code blocks ("CODE", "Copy code", "Streaming code",
  "Streaming…") moved to `strings.xml`.

## Review fixes (hardening)

Agent text is untrusted (prompt injection, a misbehaving bridge), so the parser is now bounded while parsing,
not only when rendering:

- **Block recursion bound.** List bodies recurse at most `MAX_BLOCK_NESTING` (= `MAX_LIST_DEPTH + 3`) levels.
  Deeper list markers stay literal text (rendering already lifted everything past 3 levels, so normal input is
  unchanged). `"- ".repeat(4000) + "x"` used to throw `StackOverflowError` on a 1 MB stack.
- **Thematic breaks without a regex.** `(-[ \t]*){3,}` makes `java.util.regex` recurse once per repetition and
  overflowed on a few thousand characters of `- - -`; `isThematicBreak` is now a hand-written §4.1 scan.
- **Linear bracket matching.** Each inline run precomputes the matching `]` for every `[` in one stack pass
  (same escape/code-span skipping as before), so `[[[[…` is linear instead of quadratic. Link labels are
  re-parsed at most `MAX_LINK_NESTING` (4) levels deep; deeper `[` stays literal.
- **Bounded emphasis.** "Process emphasis" uses CommonMark's `openers_bottom` lower bound (closer-only runs
  such as `a* a* …` were quadratic) and refuses to wrap past `MAX_INLINE_DEPTH` (24); the unpaired delimiters
  stay literal. Each wrap is one list splice instead of four, so a 100k-character `*a* *a* …` parses in
  ~0.25 s on a desktop JVM.
- **Autolinks** match with `Matcher.region(...).lookingAt()` instead of copying the rest of the input per `<`.
- **Defence in depth.** `parseMessageBlocks` falls back to the plain-text path (`parsePlainWithAutolinks`) for
  replies over `MARKDOWN_MAX_CHARS` (50,000) and if parsing ever throws (`StackOverflowError` or
  `RuntimeException`), so a stored reply can never crash the chat or search.
- **Deceptive links.** If a link label reads like a URL, host or e-mail address (`https://bank.example`,
  `bank.example/login`, `me@bank.example`) but the destination is a different host (a subdomain of the labelled
  host is accepted), the label renders as plain text followed by the real destination as the link:
  `https://accounts.example.com/signin (https://login.evil.example/session)`. Ordinary word labels
  ("the docs") are unchanged. The check is in the parser, so search and read-aloud see the same text.

Measured with a standalone JVM harness at `-Xss1m` (the stack of `Dispatchers.Default` workers): 4,000 to
20,000 levels of nested lists, links, emphasis and strong now parse in under 50 ms each with a tree depth of 24
or less. A 60,000-case random differential run against the previous parser showed no output differences.
Tests: `ChatMarkdownParserTest` (`adversarial nesting parses on a small stack…`, `nested emphasis stops at the
depth cap…`, `deep list markers…`, `unmatched brackets…`, `thematic breaks keep the commonmark rules…`,
`parseMessageBlocks renders very long replies as plain text`, `a link label that names another host…`,
`link host helper…`), plus the render `chat-markdown-deceptive-link-dark.png` in
`ChatTimelineFeaturesScreenshotTest`.

Deviation: the spec calls parsing "O(n) single-pass per block". It is now linear in the input, except that
removing nodes from an `ArrayList` during emphasis processing still shifts the list tail. That only matters for
adversarial input, and the 50k plain-text cutoff bounds it.

## Shared docs to update

- `docs/OFFICIAL_DOCUMENTATION.md`: CommonMark 0.31.2 and the `AnnotatedString.Builder` reference.
- `android-client-shell/README.md`: chat bullet "Agent replies render Markdown (CommonMark subset)".
- `agents.md` "Current Mobile Surface": "Chat supports Markdown rendering, in-conversation search, and
  last-turn edit/regenerate (Hermes rewind)".
