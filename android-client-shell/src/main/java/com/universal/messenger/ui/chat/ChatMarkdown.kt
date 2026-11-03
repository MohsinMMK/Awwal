package com.universal.messenger.ui.chat

/*
 * T3-F1: a small, total CommonMark 0.31.2 subset parser for chat bubbles (https://spec.commonmark.org/0.31.2/).
 *
 * Pure Kotlin with no Compose dependency, so it is unit-testable on the JVM. Supported:
 * - ATX headings (§4.2), thematic breaks (§4.1), block quotes (§5.1, one level; deeper `>` is flattened),
 *   bullet and ordered lists (§5.2, start number kept, at most [MAX_LIST_DEPTH] levels, deeper levels clamped),
 *   fenced code (reusing [splitFencedCodeBlocks]).
 * - Code spans (§6.1), emphasis/strong with the left/right-flanking rules (§6.2, `_` is not intraword),
 *   GFM `~~strikethrough~~`, inline links with optional titles (§6.3), autolinks (§6.5), bare `http(s)://`
 *   URLs (GFM extended autolinks without `www.`), backslash escapes (§2.4).
 *
 * Deliberate deviations (chat style, documented in docs/features/t3-f1-markdown-rendering.md):
 * - Soft line breaks inside a paragraph stay line breaks ([MdInline.LineBreak]) instead of joining into one line.
 * - Raw HTML (§4.6/§6.6) is never interpreted: it stays literal text.
 * - Images render their alt text only (no fetch). Tables, footnotes, task lists, setext headings, HTML blocks
 *   and reference-style links render as plain paragraphs.
 * - Links are only produced for [safeLinkUrl] destinations (http, https, mailto); others keep their text.
 *
 * The parser never throws: any malformed construct falls back to literal text. [visibleText] returns exactly the
 * text the Compose renderer appends for a block, which in-conversation search (T3-F3) relies on.
 */

internal sealed interface MdBlock {
    data class Heading(val level: Int, val inlines: List<MdInline>) : MdBlock
    data class Paragraph(val inlines: List<MdInline>) : MdBlock
    data class BulletList(val items: List<MdListItem>) : MdBlock
    data class OrderedList(val start: Int, val delimiter: Char, val items: List<MdListItem>) : MdBlock
    /** One nesting level; deeper `>` markers are flattened into this quote. */
    data class Quote(val children: List<MdBlock>) : MdBlock
    data object ThematicBreak : MdBlock
    /** Produced from [splitFencedCodeBlocks]. */
    data class Code(val language: String?, val code: String, val closed: Boolean) : MdBlock
}

/** A list item: its first paragraph plus child blocks (follow-up paragraphs and nested lists, ≤ 3 levels). */
internal data class MdListItem(val inlines: List<MdInline>, val children: List<MdBlock> = emptyList())

internal sealed interface MdInline {
    data class Text(val value: String) : MdInline
    data class Strong(val children: List<MdInline>) : MdInline
    data class Emphasis(val children: List<MdInline>) : MdInline
    data class Strike(val children: List<MdInline>) : MdInline
    data class CodeSpan(val code: String) : MdInline
    data class Link(val url: String, val title: String?, val children: List<MdInline>) : MdInline
    data object LineBreak : MdInline
}

internal const val MAX_LIST_DEPTH = 3

/** Parses an agent reply. Fenced code is split out first with [splitFencedCodeBlocks]. */
internal fun parseChatMarkdown(text: String): List<MdBlock> {
    val normalized = normalizeLineEndings(text)
    if (normalized.isBlank()) return emptyList()
    return splitFencedCodeBlocks(normalized).flatMap { segment ->
        when (segment) {
            is MessageTextSegment.Code -> listOf(MdBlock.Code(segment.language, segment.code, segment.closed))
            is MessageTextSegment.Plain -> BlockParser(segment.text.lines()).parse(depth = 0, inQuote = false)
        }
    }
}

/**
 * User bubbles: plain text (users type literal asterisks), one paragraph per blank-line separated chunk,
 * with bare `http(s)://` URLs turned into links.
 */
internal fun parsePlainWithAutolinks(text: String): List<MdBlock> {
    val normalized = polishedChatText(normalizeLineEndings(text))
    if (normalized.isBlank()) return emptyList()
    return normalized.split(Regex("\n{2,}"))
        .filter { it.isNotBlank() }
        .map { chunk -> MdBlock.Paragraph(plainInlinesWithAutolinks(chunk)) }
}

/** Allows only http, https and mailto (case-insensitive, after trimming); everything else returns null. */
internal fun safeLinkUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isISOControl() }) return null
    val colon = trimmed.indexOf(':')
    if (colon <= 0) return null
    val scheme = trimmed.substring(0, colon).lowercase()
    val rest = trimmed.substring(colon + 1)
    return when (scheme) {
        "http", "https" -> if (rest.startsWith("//") && rest.length > 2) trimmed.replace(" ", "%20") else null
        "mailto" -> if (rest.isNotBlank()) trimmed.replace(" ", "%20") else null
        else -> null
    }
}

/**
 * Exactly the text the renderer appends for this block (`AnnotatedString.text`).
 *
 * List items are separate `ParagraphStyle` paragraphs inside one `AnnotatedString`. Compose starts a new
 * paragraph at every paragraph-style boundary, and a trailing `\n` inside a paragraph would add an empty line,
 * so items are joined with no separator character (verified with a Robolectric layout probe). Follow-up
 * paragraphs inside one item are joined with `\n`. Quote children render as separate texts and are joined with
 * a virtual `\n` here; the renderer accounts for it when it maps highlight offsets.
 */
internal fun MdBlock.visibleText(): String = when (this) {
    is MdBlock.Heading -> inlines.visibleText()
    is MdBlock.Paragraph -> inlines.visibleText()
    is MdBlock.BulletList -> items.joinToString("") { it.visibleText() }
    is MdBlock.OrderedList -> items.mapIndexed { index, item ->
        orderedListPrefix(start, index, delimiter) + item.visibleText()
    }.joinToString("")
    is MdBlock.Quote -> children.joinToString("\n") { it.visibleText() }
    MdBlock.ThematicBreak -> ""
    is MdBlock.Code -> code
}

internal fun MdListItem.visibleText(): String = buildString {
    append(inlines.visibleText())
    children.forEach { child ->
        if (child is MdBlock.Paragraph) append('\n')
        append(child.visibleText())
    }
}

/** Human-readable text of a block for snippets and speech: list items and lines separated by spaces/newlines. */
internal fun MdBlock.readableText(): String = when (this) {
    is MdBlock.BulletList -> items.joinToString("\n") { it.readableText() }
    is MdBlock.OrderedList -> items.mapIndexed { index, item ->
        orderedListPrefix(start, index, delimiter) + item.readableText()
    }.joinToString("\n")
    is MdBlock.Quote -> children.joinToString("\n") { it.readableText() }
    else -> visibleText()
}

private fun MdListItem.readableText(): String = buildString {
    append(inlines.visibleText())
    children.forEach { child ->
        append('\n')
        append(child.readableText())
    }
}

internal fun List<MdInline>.visibleText(): String = buildString { this@visibleText.forEach { appendVisible(it) } }

private fun StringBuilder.appendVisible(inline: MdInline) {
    when (inline) {
        is MdInline.Text -> append(inline.value)
        is MdInline.Strong -> inline.children.forEach { appendVisible(it) }
        is MdInline.Emphasis -> inline.children.forEach { appendVisible(it) }
        is MdInline.Strike -> inline.children.forEach { appendVisible(it) }
        is MdInline.CodeSpan -> append(inline.code)
        is MdInline.Link -> inline.children.forEach { appendVisible(it) }
        MdInline.LineBreak -> append('\n')
    }
}

internal fun orderedListPrefix(start: Int, index: Int, delimiter: Char): String =
    "${start.toLong() + index}$delimiter "

private fun normalizeLineEndings(text: String): String = text.replace("\r\n", "\n").replace('\r', '\n')

// ---------------------------------------------------------------------------------------------
// Block parsing
// ---------------------------------------------------------------------------------------------

private data class ListMarker(
    val indent: Int,
    val ordered: Boolean,
    val bulletChar: Char,
    val number: Int,
    val delimiter: Char,
    val contentColumn: Int,
    val content: String
)

private val ThematicBreakRegex = Regex("^ {0,3}((\\*[ \\t]*){3,}|(-[ \\t]*){3,}|(_[ \\t]*){3,})$")
private val AtxHeadingRegex = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?(?:[ \\t]+#+)?[ \\t]*$")
private val QuoteRegex = Regex("^ {0,3}>")
private val BulletRegex = Regex("^( *)([-+*])([ \\t]+|$)(.*)$")
private val OrderedRegex = Regex("^( *)(\\d{1,9})([.)])([ \\t]+|$)(.*)$")

private fun String.leadingSpaces(): Int {
    var count = 0
    for (c in this) {
        when (c) {
            ' ' -> count++
            '\t' -> count += 4 - (count % 4)
            else -> return count
        }
    }
    return count
}

private val LeadingTabRegex = Regex("^ *\\t")

private fun String.expandLeadingTabs(): String {
    if (!LeadingTabRegex.containsMatchIn(this)) return this
    val indent = leadingSpaces()
    return " ".repeat(indent) + trimStart(' ', '\t')
}

private fun String.dropColumns(columns: Int): String {
    val expanded = expandLeadingTabs()
    val available = expanded.leadingSpaces()
    return expanded.substring(minOf(columns, available))
}

private fun isThematicBreak(line: String) = ThematicBreakRegex.matches(line)

private fun headingOf(line: String): Pair<Int, String>? {
    val match = AtxHeadingRegex.matchEntire(line) ?: return null
    val level = match.groupValues[1].length
    // `#hashtag` (no space) does not match: group 2 requires whitespace after the hashes.
    val content = match.groups[2]?.value.orEmpty()
    val afterHashes = line.trimStart(' ').drop(level)
    if (afterHashes.isNotEmpty() && afterHashes.first() != ' ' && afterHashes.first() != '\t') return null
    return level to content.trim()
}

private fun listMarkerOf(line: String): ListMarker? {
    val expanded = line.expandLeadingTabs()
    BulletRegex.matchEntire(expanded)?.let { match ->
        val indent = match.groupValues[1].length
        val spaces = match.groupValues[3]
        val content = match.groupValues[4]
        val spaceWidth = when {
            content.isEmpty() -> 1
            spaces.length > 4 -> 1
            else -> spaces.length
        }
        val extra = if (spaces.length > 4 && content.isNotEmpty()) spaces.substring(1) else ""
        return ListMarker(
            indent = indent,
            ordered = false,
            bulletChar = match.groupValues[2][0],
            number = 0,
            delimiter = ' ',
            contentColumn = indent + 1 + spaceWidth,
            content = extra + content
        )
    }
    OrderedRegex.matchEntire(expanded)?.let { match ->
        val indent = match.groupValues[1].length
        val digits = match.groupValues[2]
        val spaces = match.groupValues[4]
        val content = match.groupValues[5]
        val spaceWidth = when {
            content.isEmpty() -> 1
            spaces.length > 4 -> 1
            else -> spaces.length
        }
        val extra = if (spaces.length > 4 && content.isNotEmpty()) spaces.substring(1) else ""
        return ListMarker(
            indent = indent,
            ordered = true,
            bulletChar = ' ',
            number = digits.toIntOrNull() ?: return null,
            delimiter = match.groupValues[3][0],
            contentColumn = indent + digits.length + 1 + spaceWidth,
            content = extra + content
        )
    }
    return null
}

private fun sameListKind(a: ListMarker, b: ListMarker): Boolean =
    a.ordered == b.ordered && if (a.ordered) a.delimiter == b.delimiter else a.bulletChar == b.bulletChar

private class BlockParser(private val lines: List<String>) {
    private var index = 0

    fun parse(depth: Int, inQuote: Boolean): List<MdBlock> {
        val blocks = mutableListOf<MdBlock>()
        val paragraph = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraph.isNotEmpty()) {
                blocks += MdBlock.Paragraph(parseInlines(paragraph.joinToString("\n") { it.trim() }))
                paragraph.clear()
            }
        }

        while (index < lines.size) {
            val line = lines[index]
            if (line.isBlank()) {
                flushParagraph()
                index++
                continue
            }
            if (isThematicBreak(line)) {
                flushParagraph()
                blocks += MdBlock.ThematicBreak
                index++
                continue
            }
            val heading = headingOf(line)
            if (heading != null) {
                flushParagraph()
                blocks += MdBlock.Heading(heading.first, parseInlines(heading.second))
                index++
                continue
            }
            if (QuoteRegex.containsMatchIn(line)) {
                flushParagraph()
                val quoted = mutableListOf<String>()
                while (index < lines.size && QuoteRegex.containsMatchIn(lines[index])) {
                    quoted += stripQuoteMarkers(lines[index])
                    index++
                }
                val children = BlockParser(quoted).parse(depth, inQuote = true)
                if (inQuote) blocks += children else if (children.isNotEmpty()) blocks += MdBlock.Quote(children)
                continue
            }
            val marker = listMarkerOf(line)
            if (marker != null && (paragraph.isEmpty() || canInterruptParagraph(marker))) {
                flushParagraph()
                blocks += parseList(depth, marker)
                continue
            }
            paragraph += line
            index++
        }
        flushParagraph()
        return blocks
    }

    private fun canInterruptParagraph(marker: ListMarker): Boolean =
        marker.content.isNotBlank() && (!marker.ordered || marker.number == 1)

    /** Parses consecutive items of one list starting at [index]. Returns one or more list blocks (clamping). */
    private fun parseList(depth: Int, first: ListMarker): List<MdBlock> {
        val items = mutableListOf<MdListItem>()
        var current: ListMarker? = first
        while (current != null) {
            val marker = current
            index++
            val body = mutableListOf(marker.content)
            current = null
            while (index < lines.size) {
                val line = lines[index]
                if (line.isBlank()) {
                    val next = (index + 1 until lines.size).firstOrNull { lines[it].isNotBlank() }
                    if (next == null) {
                        index = lines.size
                        break
                    }
                    val nextLine = lines[next]
                    val nextMarker = listMarkerOf(nextLine)
                    if (nextLine.leadingSpaces() >= marker.contentColumn) {
                        body += ""
                        index++
                        continue
                    }
                    if (nextMarker != null && nextMarker.indent < marker.contentColumn && sameListKind(first, nextMarker) &&
                        !isThematicBreak(nextLine)
                    ) {
                        index = next
                        current = nextMarker
                    }
                    break
                }
                val indent = line.leadingSpaces()
                if (indent >= marker.contentColumn) {
                    body += line.dropColumns(marker.contentColumn)
                    index++
                    continue
                }
                val lineMarker = listMarkerOf(line)
                if (isThematicBreak(line)) break
                if (lineMarker != null) {
                    if (sameListKind(first, lineMarker)) current = lineMarker
                    break
                }
                if (headingOf(line) != null || QuoteRegex.containsMatchIn(line)) break
                // Lazy continuation line of the item's paragraph.
                body += line.trim()
                index++
            }
            items += buildItem(body, depth)
        }
        val clamped = clampItems(items, depth)
        return listOf(
            if (first.ordered) {
                MdBlock.OrderedList(first.number, first.delimiter, clamped)
            } else {
                MdBlock.BulletList(clamped)
            }
        )
    }

    private fun buildItem(body: List<String>, depth: Int): MdListItem {
        val parsed = BlockParser(body).parse(depth + 1, inQuote = false).flatMap { it.flattenForListItem() }
        val head = parsed.firstOrNull()
        return if (head is MdBlock.Paragraph) {
            MdListItem(head.inlines, parsed.drop(1))
        } else {
            MdListItem(emptyList(), parsed)
        }
    }

    /** At the deepest level, nested lists are lifted into the current list so nothing renders deeper. */
    private fun clampItems(items: List<MdListItem>, depth: Int): List<MdListItem> {
        if (depth + 1 < MAX_LIST_DEPTH) return items
        return items.flatMap { item -> liftNested(item) }
    }

    private fun liftNested(item: MdListItem): List<MdListItem> {
        val own = item.copy(children = item.children.filter { it !is MdBlock.BulletList && it !is MdBlock.OrderedList })
        val lifted = item.children.flatMap { child ->
            when (child) {
                is MdBlock.BulletList -> child.items.flatMap { liftNested(it) }
                is MdBlock.OrderedList -> child.items.flatMap { liftNested(it) }
                else -> emptyList()
            }
        }
        return listOf(own) + lifted
    }
}

/** List items render inside one text: only paragraphs and nested lists are kept as blocks. */
private fun MdBlock.flattenForListItem(): List<MdBlock> = when (this) {
    is MdBlock.Paragraph, is MdBlock.BulletList, is MdBlock.OrderedList -> listOf(this)
    is MdBlock.Heading -> listOf(MdBlock.Paragraph(listOf(MdInline.Strong(inlines))))
    is MdBlock.Quote -> children.flatMap { it.flattenForListItem() }
    is MdBlock.Code -> listOf(MdBlock.Paragraph(listOf(MdInline.CodeSpan(code))))
    MdBlock.ThematicBreak -> emptyList()
}

private fun stripQuoteMarkers(line: String): String {
    var rest = line
    while (true) {
        val trimmed = rest.trimStart(' ')
        if ((rest.length - trimmed.length) > 3 || !trimmed.startsWith('>')) return rest
        rest = trimmed.substring(1).let { if (it.startsWith(' ') || it.startsWith('\t')) it.substring(1) else it }
    }
}

// ---------------------------------------------------------------------------------------------
// Inline parsing
// ---------------------------------------------------------------------------------------------

private sealed interface InlineNode {
    class TextNode(val text: StringBuilder) : InlineNode
    class Delimiter(
        val char: Char,
        var count: Int,
        val originalCount: Int,
        val canOpen: Boolean,
        val canClose: Boolean
    ) : InlineNode
    class Done(val inline: MdInline) : InlineNode
}

private const val AsciiPunctuation = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

private fun Char.isMdWhitespace(): Boolean = isWhitespace() || this == ' '

private fun Char.isMdPunctuation(): Boolean {
    if (this in AsciiPunctuation) return true
    return when (Character.getType(this).toByte()) {
        Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
        Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
        Character.OTHER_PUNCTUATION, Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL,
        Character.MODIFIER_SYMBOL, Character.OTHER_SYMBOL -> true
        else -> false
    }
}

private val AutolinkRegex = Regex("^<([A-Za-z][A-Za-z0-9+.\\-]{1,31}:[^<>\\x00-\\x20]*)>")
private val EmailAutolinkRegex = Regex(
    "^<([a-zA-Z0-9.!#$%&'*+/=?^_`{|}~\\-]+@[a-zA-Z0-9](?:[a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?" +
        "(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])?)*)>"
)

internal fun parseInlines(source: String): List<MdInline> = InlineParser(source).parse()

private fun plainInlinesWithAutolinks(text: String): List<MdInline> {
    val result = mutableListOf<MdInline>()
    val buffer = StringBuilder()
    fun flush() {
        if (buffer.isNotEmpty()) {
            result += MdInline.Text(buffer.toString())
            buffer.clear()
        }
    }
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c == '\n') {
            flush()
            result += MdInline.LineBreak
            i++
            continue
        }
        val url = bareUrlAt(text, i)
        if (url != null) {
            flush()
            result += MdInline.Link(url, null, listOf(MdInline.Text(url)))
            i += url.length
            continue
        }
        buffer.append(c)
        i++
    }
    flush()
    return result
}

/** GFM-style extended autolink for `http(s)://` only, with trailing punctuation and unbalanced `)`/`]` trimmed. */
private fun bareUrlAt(text: String, start: Int): String? {
    val lower = text.regionMatches(start, "https://", 0, 8, ignoreCase = true) ||
        text.regionMatches(start, "http://", 0, 7, ignoreCase = true)
    if (!lower) return null
    if (start > 0) {
        val before = text[start - 1]
        if (!(before.isMdWhitespace() || before in "*_~(\"'")) return null
    }
    var end = start
    while (end < text.length && !text[end].isMdWhitespace() && text[end] != '<') end++
    var candidate = text.substring(start, end)
    while (candidate.isNotEmpty()) {
        val last = candidate.last()
        val trim = when (last) {
            '?', '!', '.', ',', ':', '*', '_', '~', ';', '"', '\'' -> true
            ')' -> candidate.count { it == ')' } > candidate.count { it == '(' }
            ']' -> candidate.count { it == ']' } > candidate.count { it == '[' }
            else -> false
        }
        if (!trim) break
        candidate = candidate.dropLast(1)
    }
    val schemeEnd = candidate.indexOf("://") + 3
    if (candidate.length <= schemeEnd) return null
    return safeLinkUrl(candidate)?.let { candidate }
}

private class InlineParser(private val s: String) {
    private val nodes = mutableListOf<InlineNode>()

    fun parse(): List<MdInline> {
        tokenize()
        processEmphasis()
        return toInlines(nodes)
    }

    private fun appendText(text: CharSequence) {
        val last = nodes.lastOrNull()
        if (last is InlineNode.TextNode) last.text.append(text) else nodes += InlineNode.TextNode(StringBuilder(text))
    }

    private fun appendText(c: Char) = appendText(c.toString())

    private fun tokenize() {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' && i + 1 < s.length && s[i + 1] in AsciiPunctuation -> {
                    appendText(s[i + 1])
                    i += 2
                }
                c == '\n' -> {
                    nodes += InlineNode.Done(MdInline.LineBreak)
                    i++
                    while (i < s.length && (s[i] == ' ' || s[i] == '\t')) i++
                }
                c == '`' -> i = codeSpan(i)
                c == '<' -> i = autolink(i)
                c == '!' && i + 1 < s.length && s[i + 1] == '[' -> {
                    val link = linkAt(i + 1)
                    if (link != null) {
                        // Images are descoped: only the alt text is shown, nothing is fetched.
                        link.label.forEach { nodes += InlineNode.Done(it) }
                        i = link.end
                    } else {
                        appendText(c)
                        i++
                    }
                }
                c == '[' -> {
                    val link = linkAt(i)
                    if (link != null) {
                        val safe = safeLinkUrl(link.destination)
                        if (safe != null) {
                            nodes += InlineNode.Done(MdInline.Link(safe, link.title, link.label))
                        } else {
                            link.label.forEach { nodes += InlineNode.Done(it) }
                        }
                        i = link.end
                    } else {
                        appendText(c)
                        i++
                    }
                }
                c == '*' || c == '_' -> i = delimiterRun(i, c)
                c == '~' -> {
                    var end = i
                    while (end < s.length && s[end] == '~') end++
                    if (end - i == 2) delimiterRun(i, '~') else appendText(s.substring(i, end))
                    i = end
                }
                (c == 'h' || c == 'H') && bareUrlAt(s, i) != null -> {
                    val url = requireNotNull(bareUrlAt(s, i))
                    nodes += InlineNode.Done(MdInline.Link(url, null, listOf(MdInline.Text(url))))
                    i += url.length
                }
                else -> {
                    appendText(c)
                    i++
                }
            }
        }
    }

    private fun codeSpan(start: Int): Int {
        var runEnd = start
        while (runEnd < s.length && s[runEnd] == '`') runEnd++
        val runLength = runEnd - start
        var search = runEnd
        while (search < s.length) {
            val open = s.indexOf('`', search)
            if (open < 0) break
            var close = open
            while (close < s.length && s[close] == '`') close++
            if (close - open == runLength) {
                var code = s.substring(runEnd, open).replace('\n', ' ')
                if (code.length >= 2 && code.first() == ' ' && code.last() == ' ' && code.isNotBlank()) {
                    code = code.substring(1, code.length - 1)
                }
                nodes += InlineNode.Done(MdInline.CodeSpan(code))
                return close
            }
            search = close
        }
        appendText(s.substring(start, runEnd))
        return runEnd
    }

    private fun autolink(start: Int): Int {
        val rest = s.substring(start)
        AutolinkRegex.find(rest)?.let { match ->
            val raw = match.groupValues[1]
            val safe = safeLinkUrl(raw)
            nodes += InlineNode.Done(
                if (safe != null) MdInline.Link(safe, null, listOf(MdInline.Text(raw))) else MdInline.Text(raw)
            )
            return start + match.value.length
        }
        EmailAutolinkRegex.find(rest)?.let { match ->
            val raw = match.groupValues[1]
            nodes += InlineNode.Done(MdInline.Link("mailto:$raw", null, listOf(MdInline.Text(raw))))
            return start + match.value.length
        }
        // Raw HTML is never interpreted: `<` stays literal.
        appendText('<')
        return start + 1
    }

    private class ParsedLink(val label: List<MdInline>, val destination: String, val title: String?, val end: Int)

    /** Inline link `[label](destination "title")` starting at the `[` at [open]; null when not a link. */
    private fun linkAt(open: Int): ParsedLink? {
        var depth = 0
        var i = open
        var closeBracket = -1
        while (i < s.length) {
            when (s[i]) {
                '\\' -> i++
                '`' -> {
                    var runEnd = i
                    while (runEnd < s.length && s[runEnd] == '`') runEnd++
                    val run = s.substring(i, runEnd)
                    val closing = s.indexOf(run, runEnd)
                    i = if (closing >= 0) closing + run.length - 1 else runEnd - 1
                }
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) {
                        closeBracket = i
                        break
                    }
                }
            }
            i++
        }
        if (closeBracket < 0 || closeBracket + 1 >= s.length || s[closeBracket + 1] != '(') return null
        var p = closeBracket + 2
        fun skipSpaces() {
            while (p < s.length && (s[p] == ' ' || s[p] == '\t' || s[p] == '\n')) p++
        }
        skipSpaces()
        val destination: String
        if (p < s.length && s[p] == '<') {
            val end = s.indexOf('>', p + 1)
            if (end < 0 || s.substring(p + 1, end).contains('\n')) return null
            destination = unescape(s.substring(p + 1, end))
            p = end + 1
        } else {
            val startDest = p
            var parens = 0
            while (p < s.length) {
                val c = s[p]
                if (c == '\\' && p + 1 < s.length && s[p + 1] in AsciiPunctuation) {
                    p += 2
                    continue
                }
                if (c.isMdWhitespace() || c.isISOControl()) break
                if (c == '(') parens++
                if (c == ')') {
                    if (parens == 0) break
                    parens--
                }
                p++
            }
            if (parens != 0) return null
            destination = unescape(s.substring(startDest, p))
        }
        val beforeTitle = p
        skipSpaces()
        var title: String? = null
        if (p < s.length && p > beforeTitle && s[p] in "\"'(") {
            val closer = if (s[p] == '(') ')' else s[p]
            var q = p + 1
            val builder = StringBuilder()
            while (q < s.length && s[q] != closer) {
                if (s[q] == '\\' && q + 1 < s.length && s[q + 1] in AsciiPunctuation) {
                    builder.append(s[q + 1])
                    q += 2
                    continue
                }
                builder.append(s[q])
                q++
            }
            if (q >= s.length) return null
            title = builder.toString()
            p = q + 1
            skipSpaces()
        }
        if (p >= s.length || s[p] != ')') return null
        val label = InlineParser(s.substring(open + 1, closeBracket)).parse().flatMap { it.withoutLinks() }
        return ParsedLink(label, destination, title, p + 1)
    }

    private fun unescape(value: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            if (value[i] == '\\' && i + 1 < value.length && value[i + 1] in AsciiPunctuation) {
                out.append(value[i + 1])
                i += 2
            } else {
                out.append(value[i])
                i++
            }
        }
        return out.toString()
    }

    private fun delimiterRun(start: Int, c: Char): Int {
        var end = start
        while (end < s.length && s[end] == c) end++
        val before = if (start == 0) ' ' else s[start - 1]
        val after = if (end >= s.length) ' ' else s[end]
        val leftFlanking = !after.isMdWhitespace() &&
            (!after.isMdPunctuation() || before.isMdWhitespace() || before.isMdPunctuation())
        val rightFlanking = !before.isMdWhitespace() &&
            (!before.isMdPunctuation() || after.isMdWhitespace() || after.isMdPunctuation())
        val (canOpen, canClose) = if (c == '_') {
            (leftFlanking && (!rightFlanking || before.isMdPunctuation())) to
                (rightFlanking && (!leftFlanking || after.isMdPunctuation()))
        } else {
            leftFlanking to rightFlanking
        }
        val count = end - start
        nodes += InlineNode.Delimiter(c, count, count, canOpen, canClose)
        return end
    }

    /** CommonMark "process emphasis" (§6.2 / appendix), simplified: no openers_bottom optimisation. */
    private fun processEmphasis() {
        var closerIndex = 0
        while (closerIndex < nodes.size) {
            val closer = nodes[closerIndex] as? InlineNode.Delimiter
            if (closer == null || !closer.canClose || closer.count == 0) {
                closerIndex++
                continue
            }
            var openerIndex = closerIndex - 1
            var opener: InlineNode.Delimiter? = null
            while (openerIndex >= 0) {
                val candidate = nodes[openerIndex] as? InlineNode.Delimiter
                if (candidate != null && candidate.char == closer.char && candidate.canOpen && candidate.count > 0) {
                    val oddMatch = (candidate.canClose || closer.canOpen) &&
                        (candidate.originalCount + closer.originalCount) % 3 == 0 &&
                        !(candidate.originalCount % 3 == 0 && closer.originalCount % 3 == 0)
                    val strikeMismatch = closer.char == '~' && candidate.count != closer.count
                    if (!oddMatch && !strikeMismatch) {
                        opener = candidate
                        break
                    }
                }
                openerIndex--
            }
            if (opener == null) {
                closerIndex++
                continue
            }
            val use = when {
                closer.char == '~' -> 2
                opener.count >= 2 && closer.count >= 2 -> 2
                else -> 1
            }
            val inner = nodes.subList(openerIndex + 1, closerIndex).toList()
            val children = toInlines(inner)
            val wrapped = when {
                closer.char == '~' -> MdInline.Strike(children)
                use == 2 -> MdInline.Strong(children)
                else -> MdInline.Emphasis(children)
            }
            repeat(closerIndex - openerIndex - 1) { nodes.removeAt(openerIndex + 1) }
            nodes.add(openerIndex + 1, InlineNode.Done(wrapped))
            opener.count -= use
            closer.count -= use
            closerIndex = openerIndex + 2
            if (opener.count == 0) {
                nodes.removeAt(openerIndex)
                closerIndex--
            }
            if (closer.count == 0) {
                nodes.removeAt(closerIndex)
            }
        }
    }

    private fun toInlines(list: List<InlineNode>): List<MdInline> {
        val result = mutableListOf<MdInline>()
        val buffer = StringBuilder()
        fun flush() {
            if (buffer.isNotEmpty()) {
                result += MdInline.Text(buffer.toString())
                buffer.clear()
            }
        }
        list.forEach { node ->
            when (node) {
                is InlineNode.TextNode -> buffer.append(node.text)
                is InlineNode.Delimiter -> repeat(node.count) { buffer.append(node.char) }
                is InlineNode.Done -> {
                    val inline = node.inline
                    if (inline is MdInline.Text) {
                        buffer.append(inline.value)
                    } else {
                        flush()
                        result += inline
                    }
                }
            }
        }
        flush()
        return result
    }
}

private fun MdInline.withoutLinks(): List<MdInline> = when (this) {
    is MdInline.Link -> children
    is MdInline.Strong -> listOf(MdInline.Strong(children.flatMap { it.withoutLinks() }))
    is MdInline.Emphasis -> listOf(MdInline.Emphasis(children.flatMap { it.withoutLinks() }))
    is MdInline.Strike -> listOf(MdInline.Strike(children.flatMap { it.withoutLinks() }))
    else -> listOf(this)
}
