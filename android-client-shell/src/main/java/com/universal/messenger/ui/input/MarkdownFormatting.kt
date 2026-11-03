package com.universal.messenger.ui.input

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/**
 * Pure CommonMark 0.31.2 editing helpers for the composer formatting toolbar.
 *
 * Every function takes the current text plus a selection (`selectionStart <= selectionEnd`,
 * end exclusive, the same convention as `TextRange.min`/`max`) and returns the complete next
 * text and selection. Edits that would exceed [maxLength] are no-ops (the original text and
 * selection are returned), mirroring `InputTransformation.maxLength` for typed input.
 *
 * Syntax references (https://spec.commonmark.org/0.31.2/): `*emphasis*`, `**strong emphasis**`,
 * code spans delimited by equal-length backtick strings, `- ` bullet list markers, and inline
 * links `[text](destination)` whose destination is wrapped in `<…>` when it contains spaces.
 */
data class MarkdownEdit(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int
)

enum class InlineMarker(val token: String) {
    Bold("**"),
    Italic("*"),
    Code("`")
}

private fun unchanged(text: String, start: Int, end: Int) = MarkdownEdit(text, start, end)

private fun normalized(text: String, start: Int, end: Int): Pair<Int, Int> {
    val s = start.coerceIn(0, text.length)
    val e = end.coerceIn(0, text.length)
    return minOf(s, e) to maxOf(s, e)
}

private fun runBefore(text: String, index: Int, char: Char): Int {
    var count = 0
    var i = index - 1
    while (i >= 0 && text[i] == char) {
        count++
        i--
    }
    return count
}

private fun runAfter(text: String, index: Int, char: Char): Int {
    var count = 0
    var i = index
    while (i < text.length && text[i] == char) {
        count++
        i++
    }
    return count
}

private fun longestBacktickRun(value: String): Int {
    var longest = 0
    var current = 0
    value.forEach { char ->
        if (char == '`') {
            current++
            longest = maxOf(longest, current)
        } else {
            current = 0
        }
    }
    return longest
}

/** Describes the delimiters that currently surround a selection, if any. */
private data class InlineWrap(val openStart: Int, val openLength: Int, val closeStart: Int, val closeLength: Int)

private fun starWrap(text: String, start: Int, end: Int, marker: InlineMarker): InlineWrap? {
    val left = runBefore(text, start, '*')
    val right = runAfter(text, end, '*')
    return when (marker) {
        // `**x**` and the strong half of `***x***`.
        InlineMarker.Bold -> if (left in 2..3 && right in 2..3) {
            InlineWrap(start - 2, 2, end, 2)
        } else {
            null
        }
        // A single `*` that is not part of `**`; `***x***` also carries emphasis.
        InlineMarker.Italic -> if ((left == 1 || left == 3) && (right == 1 || right == 3)) {
            InlineWrap(start - 1, 1, end, 1)
        } else {
            null
        }
        InlineMarker.Code -> null
    }
}

private fun codeWrap(text: String, start: Int, end: Int): InlineWrap? {
    val left = runBefore(text, start, '`')
    val right = runAfter(text, end, '`')
    if (left >= 1 && left == right) return InlineWrap(start - left, left, end, right)
    // Padded form produced for content containing backticks: "`` a`b ``".
    if (start >= 1 && end < text.length && text[start - 1] == ' ' && text[end] == ' ') {
        val paddedLeft = runBefore(text, start - 1, '`')
        val paddedRight = runAfter(text, end + 1, '`')
        if (paddedLeft >= 1 && paddedLeft == paddedRight) {
            return InlineWrap(start - 1 - paddedLeft, paddedLeft + 1, end, paddedRight + 1)
        }
    }
    return null
}

private fun findWrap(text: String, start: Int, end: Int, marker: InlineMarker): InlineWrap? =
    if (marker == InlineMarker.Code) codeWrap(text, start, end) else starWrap(text, start, end, marker)

/** True when the selection (or caret) sits directly inside a pair of [marker] delimiters. */
fun isInlineActive(text: String, selectionStart: Int, selectionEnd: Int, marker: InlineMarker): Boolean {
    val (start, end) = normalized(text, selectionStart, selectionEnd)
    return findWrap(text, start, end, marker) != null
}

/**
 * Wraps the selection in [marker] (or inserts an empty pair with the caret between them), or
 * removes the delimiters when the selection is already wrapped. The selection stays on the inner
 * text so toggles can be chained.
 */
fun toggleInline(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    marker: InlineMarker,
    maxLength: Int = ComposerMaxLength
): MarkdownEdit {
    val (start, end) = normalized(text, selectionStart, selectionEnd)
    findWrap(text, start, end, marker)?.let { wrap ->
        val next = buildString {
            append(text, 0, wrap.openStart)
            append(text, start, end)
            append(text, wrap.closeStart + wrap.closeLength, text.length)
        }
        val newStart = wrap.openStart
        return MarkdownEdit(next, newStart, newStart + (end - start))
    }

    val selected = text.substring(start, end)
    val (open, close) = when (marker) {
        InlineMarker.Code -> {
            val run = longestBacktickRun(selected)
            if (run == 0) {
                "`" to "`"
            } else {
                // CommonMark code spans: the fence must differ from any backtick run inside the
                // content, and one leading/trailing space is stripped when both are present.
                val fence = "`".repeat(maxOf(2, run + 1))
                "$fence " to " $fence"
            }
        }
        else -> marker.token to marker.token
    }
    if (text.length + open.length + close.length > maxLength) return unchanged(text, selectionStart, selectionEnd)
    val next = buildString {
        append(text, 0, start)
        append(open)
        append(selected)
        append(close)
        append(text, end, text.length)
    }
    val innerStart = start + open.length
    return MarkdownEdit(next, innerStart, innerStart + selected.length)
}

private const val BulletPrefix = "- "

private data class LineSpan(val start: Int, val end: Int)

private fun touchedLines(text: String, start: Int, end: Int): List<LineSpan> {
    val firstLineStart = if (start == 0) 0 else text.lastIndexOf('\n', start - 1) + 1
    // A selection that ends right after a newline does not touch the following line.
    val lastAnchor = if (end > start && text[end - 1] == '\n') end - 1 else end
    val lines = mutableListOf<LineSpan>()
    var lineStart = firstLineStart
    while (true) {
        val newline = text.indexOf('\n', lineStart)
        val lineEnd = if (newline == -1) text.length else newline
        lines += LineSpan(lineStart, lineEnd)
        if (newline == -1 || lineEnd >= lastAnchor) break
        lineStart = newline + 1
    }
    return lines
}

private fun List<LineSpan>.contentLines(text: String): List<LineSpan> =
    if (size == 1) this else filter { text.substring(it.start, it.end).isNotBlank() }

/** True when every non-blank line touched by the selection starts with the `- ` marker. */
fun isBulletListActive(text: String, selectionStart: Int, selectionEnd: Int): Boolean {
    val (start, end) = normalized(text, selectionStart, selectionEnd)
    val lines = touchedLines(text, start, end).contentLines(text)
    return lines.isNotEmpty() && lines.all { text.startsWith(BulletPrefix, it.start) }
}

/** Adds `- ` to every touched line, or removes it when all of them already carry it. */
fun toggleBulletList(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    maxLength: Int = ComposerMaxLength
): MarkdownEdit {
    val (start, end) = normalized(text, selectionStart, selectionEnd)
    val targets = touchedLines(text, start, end).contentLines(text)
    if (targets.isEmpty()) return unchanged(text, selectionStart, selectionEnd)
    val remove = targets.all { text.startsWith(BulletPrefix, it.start) }
    val edits = if (remove) {
        targets.map { it.start to -BulletPrefix.length }
    } else {
        targets.filterNot { text.startsWith(BulletPrefix, it.start) }.map { it.start to BulletPrefix.length }
    }
    val growth = edits.sumOf { it.second }
    if (text.length + growth > maxLength) return unchanged(text, selectionStart, selectionEnd)

    val next = StringBuilder(text)
    edits.asReversed().forEach { (lineStart, delta) ->
        if (delta > 0) next.insert(lineStart, BulletPrefix) else next.delete(lineStart, lineStart + BulletPrefix.length)
    }

    fun map(position: Int): Int {
        var shifted = position
        edits.forEach { (lineStart, delta) ->
            if (delta > 0) {
                if (position >= lineStart) shifted += delta
            } else if (position >= lineStart) {
                shifted -= minOf(-delta, position - lineStart)
            }
        }
        return shifted
    }
    return MarkdownEdit(next.toString(), map(start), map(end))
}

private val AllowedLinkSchemes = setOf("http", "https")

/**
 * Accepts only absolute `http`/`https` URLs with a host. Rejects `javascript:`, `file:`,
 * `content:`, `intent:` and anything else a downstream Markdown renderer might make clickable.
 */
fun isValidLinkUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isEmpty() || trimmed.any { it == '\n' || it == '\r' || it == '<' || it == '>' }) return false
    val uri = try {
        URI(trimmed.replace(" ", "%20"))
    } catch (_: URISyntaxException) {
        return false
    }
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    return scheme in AllowedLinkSchemes && !uri.host.isNullOrBlank()
}

private fun escapeLinkLabel(label: String): String = buildString {
    label.replace('\n', ' ').forEach { char ->
        if (char == '[' || char == ']' || char == '\\') append('\\')
        append(char)
    }
}

/** Formats a CommonMark inline link, or null when [url] is not an allowed http(s) link. */
fun markdownLink(label: String, url: String): String? {
    if (!isValidLinkUrl(url)) return null
    val destination = url.trim()
    val needsPointyBrackets = destination.any { it == ' ' || it == '(' || it == ')' }
    val formattedDestination = if (needsPointyBrackets) "<$destination>" else destination
    val visibleLabel = label.trim().ifEmpty { destination }
    return "[${escapeLinkLabel(visibleLabel)}]($formattedDestination)"
}

/** Replaces the selection with `[label](url)` and places the caret after it. */
fun insertLink(
    text: String,
    selectionStart: Int,
    selectionEnd: Int,
    label: String,
    url: String,
    maxLength: Int = ComposerMaxLength
): MarkdownEdit {
    val (start, end) = normalized(text, selectionStart, selectionEnd)
    val link = markdownLink(label, url) ?: return unchanged(text, selectionStart, selectionEnd)
    if (text.length - (end - start) + link.length > maxLength) return unchanged(text, selectionStart, selectionEnd)
    val next = text.substring(0, start) + link + text.substring(end)
    val caret = start + link.length
    return MarkdownEdit(next, caret, caret)
}

/**
 * Applies a [MarkdownEdit] as one `TextFieldState.edit` transaction (a single undo step), as in
 * the official "Updating the state (complex)" migration recipe.
 */
fun TextFieldState.applyMarkdownEdit(transform: (text: String, start: Int, end: Int) -> MarkdownEdit) {
    val current = text.toString()
    val currentSelection = selection
    val next = transform(current, currentSelection.min, currentSelection.max)
    if (next.text == current &&
        next.selectionStart == currentSelection.min &&
        next.selectionEnd == currentSelection.max
    ) {
        return
    }
    edit {
        if (next.text != current) replace(0, length, next.text)
        selection = TextRange(
            next.selectionStart.coerceIn(0, next.text.length),
            next.selectionEnd.coerceIn(0, next.text.length)
        )
    }
}
