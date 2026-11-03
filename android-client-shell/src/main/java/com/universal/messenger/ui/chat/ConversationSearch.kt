package com.universal.messenger.ui.chat

import java.util.Locale

/*
 * T3-F3: in-conversation search over the rendered visible text of each bubble (T3-F1 blocks), so Markdown markers
 * are not matchable while link text and code are. Pure Kotlin, unit-tested on the JVM. Searches only messages
 * loaded for the active session (Room); queries are never sent anywhere.
 */

internal data class SearchMatchKey(val itemId: String, val blockIndex: Int, val start: Int)

/** One match: [key] holds the start offset in the block's visible text; [end] is exclusive. */
internal data class SearchMatch(val key: SearchMatchKey, val end: Int)

internal data class MessageSearchHit(
    val itemId: String,
    val author: ChatMessageAuthor,
    val authorLabel: String,
    val timestamp: String,
    val snippet: String,
    val snippetRanges: List<IntRange>,
    val matchCount: Int
)

internal data class ConversationSearchResult(
    val query: String,
    /** Timeline order, oldest to newest, so "next" moves down. */
    val matches: List<SearchMatch>,
    /** Newest message first. */
    val hits: List<MessageSearchHit>,
    val capped: Boolean
) {
    companion object {
        val Empty = ConversationSearchResult("", emptyList(), emptyList(), capped = false)
    }
}

internal const val SEARCH_MATCH_CAP = 999
internal const val SEARCH_QUERY_MAX_LENGTH = 200
private const val SNIPPET_CONTEXT = 32

/** Memoises per-bubble block texts (LRU, 256 entries) keyed by bubble id and text hash. Thread-safe. */
internal class ConversationSearchIndex(private val maxEntries: Int = 256) {
    private val cache = object : LinkedHashMap<String, List<String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean =
            size > maxEntries
    }

    fun blockTexts(message: ChatMessageUi): List<String> {
        val key = "${message.id}:${message.text.hashCode()}"
        synchronized(cache) { cache[key]?.let { return it } }
        val texts = parseMessageBlocks(message.text, message.author == ChatMessageAuthor.User).map { it.visibleText() }
        synchronized(cache) { cache[key] = texts }
        return texts
    }
}

/**
 * Case-insensitive, locale-aware search: both sides are lower-cased with [locale] one code point at a time, and
 * offsets are mapped back to the original text, so length-changing case mappings stay correct.
 */
internal fun searchConversation(
    items: List<ChatTimelineItem>,
    query: String,
    locale: Locale,
    cap: Int = SEARCH_MATCH_CAP,
    index: ConversationSearchIndex = ConversationSearchIndex(),
    youLabel: String = "You",
    assistantLabel: String = "Assistant"
): ConversationSearchResult {
    val trimmed = query.take(SEARCH_QUERY_MAX_LENGTH).trim()
    if (trimmed.isEmpty()) return ConversationSearchResult.Empty
    val needle = foldCase(trimmed, locale).folded
    val matches = mutableListOf<SearchMatch>()
    val hits = mutableListOf<MessageSearchHit>()
    var capped = false
    loop@ for (item in items) {
        val bubble = item as? ChatTimelineItem.Bubble ?: continue
        val message = bubble.message
        if (message.isStreaming) continue
        val texts = index.blockTexts(message)
        var messageMatches = 0
        var firstBlock = -1
        var firstBlockRanges = emptyList<IntRange>()
        for ((blockIndex, text) in texts.withIndex()) {
            val ranges = findAll(text, needle, locale)
            if (ranges.isEmpty()) continue
            for (range in ranges) {
                if (matches.size >= cap) {
                    capped = true
                    break
                }
                matches += SearchMatch(SearchMatchKey(message.id, blockIndex, range.first), range.last + 1)
                messageMatches++
            }
            if (firstBlock < 0) {
                firstBlock = blockIndex
                firstBlockRanges = ranges
            }
            if (capped) break
        }
        if (messageMatches > 0) {
            val (snippet, snippetRanges) = snippetAround(texts[firstBlock], firstBlockRanges)
            hits += MessageSearchHit(
                itemId = message.id,
                author = message.author,
                authorLabel = if (message.author == ChatMessageAuthor.User) {
                    youLabel
                } else {
                    message.authorLabel?.takeIf { it.isNotBlank() } ?: assistantLabel
                },
                timestamp = message.timestamp,
                snippet = snippet,
                snippetRanges = snippetRanges,
                matchCount = messageMatches
            )
        }
        if (capped) break@loop
    }
    return ConversationSearchResult(trimmed, matches, hits.asReversed().toList(), capped)
}

private class Folded(val folded: String, val origin: IntArray, val originEnd: IntArray)

private fun foldCase(text: String, locale: Locale): Folded {
    val out = StringBuilder(text.length)
    val origin = ArrayList<Int>(text.length)
    val originEnd = ArrayList<Int>(text.length)
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val width = Character.charCount(cp)
        val lowered = String(Character.toChars(cp)).lowercase(locale)
        lowered.forEach { c ->
            out.append(c)
            origin += i
            originEnd += i + width
        }
        i += width
    }
    return Folded(out.toString(), origin.toIntArray(), originEnd.toIntArray())
}

/** Non-overlapping matches of an already folded [needle] in [text], as original-text ranges (inclusive). */
internal fun findAll(text: String, needle: String, locale: Locale): List<IntRange> {
    if (needle.isEmpty() || text.isEmpty()) return emptyList()
    val folded = foldCase(text, locale)
    val ranges = mutableListOf<IntRange>()
    var from = 0
    while (from <= folded.folded.length - needle.length) {
        val at = folded.folded.indexOf(needle, from)
        if (at < 0) break
        val start = folded.origin[at]
        val end = folded.originEnd[at + needle.length - 1]
        ranges += start until end
        from = at + needle.length
    }
    return ranges
}

/** A one-line window around the first match; newlines become spaces so offsets are preserved. */
internal fun snippetAround(text: String, ranges: List<IntRange>): Pair<String, List<IntRange>> {
    val first = ranges.firstOrNull() ?: return text.take(SNIPPET_CONTEXT * 2) to emptyList()
    var start = (first.first - SNIPPET_CONTEXT).coerceAtLeast(0)
    var end = (first.last + 1 + SNIPPET_CONTEXT * 2).coerceAtMost(text.length)
    if (start > 0) {
        val space = text.lastIndexOf(' ', first.first - 1).takeIf { it in start until first.first }
        if (space != null) start = space + 1
    }
    if (end < text.length) {
        val space = text.indexOf(' ', end).takeIf { it in end until (end + 12).coerceAtMost(text.length) }
        if (space != null) end = space
    }
    val prefix = if (start > 0) "…" else ""
    val suffix = if (end < text.length) "…" else ""
    val body = text.substring(start, end).replace('\n', ' ')
    val shifted = ranges.mapNotNull { range ->
        if (range.first < start || range.last >= end) {
            null
        } else {
            (range.first - start + prefix.length)..(range.last - start + prefix.length)
        }
    }
    return prefix + body + suffix to shifted
}

/** Highlight ranges for one bubble, by block index. */
internal fun ConversationSearchResult.highlightsFor(itemId: String): Map<Int, List<IntRange>> =
    matches.filter { it.key.itemId == itemId }
        .groupBy({ it.key.blockIndex }, { it.key.start until it.end })

/** All bubbles' highlights, with the current match flagged (non-colour cues are applied by the renderer). */
internal fun ConversationSearchResult.blockHighlights(current: SearchMatch?): Map<String, BlockHighlights> =
    matches.groupBy { it.key.itemId }.mapValues { (_, itemMatches) ->
        itemMatches.groupBy({ it.key.blockIndex }) { match ->
            HighlightRange(match.key.start, match.end, isCurrent = match == current)
        }
    }

/** Wrapping navigation: from "no current match" forward goes to the first, backward to the last. */
internal fun nextMatchIndex(current: Int, size: Int, forward: Boolean): Int {
    if (size <= 0) return -1
    if (current !in 0 until size) return if (forward) 0 else size - 1
    return if (forward) (current + 1) % size else (current - 1 + size) % size
}

/**
 * Keeps the current match after live updates: the same key if it still exists, else the first match in the
 * same bubble, else the previous index clamped into range, else -1 when nothing matches.
 */
internal fun reconcileCurrentMatch(
    previous: SearchMatchKey?,
    result: ConversationSearchResult,
    previousIndex: Int = -1
): Int {
    if (result.matches.isEmpty() || previous == null) return -1
    result.matches.indexOfFirst { it.key == previous }.takeIf { it >= 0 }?.let { return it }
    result.matches.indexOfFirst { it.key.itemId == previous.itemId }.takeIf { it >= 0 }?.let { return it }
    return if (previousIndex >= 0) previousIndex.coerceIn(0, result.matches.lastIndex) else -1
}

/**
 * The `LazyColumn` index of a history item in [ChatTimeline]: slot 0 is an always-present empty item
 * (key "connection-banner"; the banner itself is pinned above the list in ChatShell). History items are only rendered without the no-agent placeholder, so the
 * placeholder case returns null.
 */
internal fun chatTimelineLazyIndex(
    historyItems: List<ChatTimelineItem>,
    itemId: String,
    hasNoAgentPlaceholder: Boolean
): Int? {
    if (hasNoAgentPlaceholder) return null
    val index = historyItems.indexOfFirst { it.id == itemId }
    return if (index < 0) null else index + TIMELINE_LEADING_SLOTS
}

/** Number of always-present items before the history in [ChatTimeline] (the connection banner). */
internal const val TIMELINE_LEADING_SLOTS = 1
