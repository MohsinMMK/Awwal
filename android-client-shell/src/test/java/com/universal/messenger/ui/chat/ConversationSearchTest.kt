package com.universal.messenger.ui.chat

import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.RunPhaseUi
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationSearchTest {
    private fun bubble(id: String, text: String, user: Boolean = false, label: String? = "Hermes", messageId: Int = 0) =
        ChatTimelineItem.Bubble(
            ChatMessageUi(
                id = id,
                author = if (user) ChatMessageAuthor.User else ChatMessageAuthor.Assistant,
                text = text,
                timestamp = "09:4${id.last()}",
                authorLabel = label,
                messageId = messageId
            )
        )

    private fun search(items: List<ChatTimelineItem>, query: String, locale: Locale = Locale.US, cap: Int = 999) =
        searchConversation(items, query, locale, cap)

    @Test
    fun caseInsensitiveAndLocaleAware() {
        val items = listOf(bubble("a1", "Gateway HEALTH is fine"), bubble("a2", "İstanbul office"))
        assertEquals(1, search(items, "health").matches.size)
        assertEquals(1, search(items, "GATEWAY").matches.size)
        // Turkish dotted capital I lower-cases to plain "i" only under the Turkish locale.
        assertEquals(1, search(items, "istanbul", Locale.forLanguageTag("tr")).matches.size)
        val match = search(items, "istanbul", Locale.forLanguageTag("tr")).matches.single()
        assertEquals(0, match.key.start)
        assertEquals("İstanbul".length, match.end)
    }

    @Test
    fun multipleMatchesPerBlockAndAcrossBlocks() {
        val items = listOf(bubble("a1", "gateway one gateway two\n\nthird gateway"))
        val result = search(items, "gateway")
        assertEquals(3, result.matches.size)
        assertEquals(listOf(0, 0, 1), result.matches.map { it.key.blockIndex })
        assertEquals(listOf(0, 12, 6), result.matches.map { it.key.start })
        assertEquals(3, result.hits.single().matchCount)
    }

    @Test
    fun markdownMarkersAreNotMatchableButVisibleTextIs() {
        val items = listOf(bubble("a1", "**bold** and [link text](https://hidden.example) then\n\n```\ncode here\n```"))
        assertTrue(search(items, "**").matches.isEmpty())
        assertTrue(search(items, "hidden.example").matches.isEmpty())
        assertEquals(1, search(items, "link text").matches.size)
        assertEquals(1, search(items, "code here").matches.size)
        assertEquals(1, search(items, "bold and").matches.size)
        // User bubbles are plain text: their asterisks are visible and matchable.
        assertEquals(2, search(listOf(bubble("u1", "**literal**", user = true)), "**").matches.size)
    }

    @Test
    fun matchesAreInTimelineOrderAndHitsNewestFirst() {
        val items = listOf(
            bubble("u1", "deploy please", user = true),
            ChatTimelineItem.CommandEvent("cmd", "/deploy"),
            bubble("a2", "deploy started"),
            bubble("a3", "nothing here"),
            bubble("u4", "deploy again", user = true)
        )
        val result = search(items, "deploy")
        assertEquals(listOf("u1", "a2", "u4"), result.matches.map { it.key.itemId })
        assertEquals(listOf("u4", "a2", "u1"), result.hits.map { it.itemId })
        assertEquals("You", result.hits.first().authorLabel)
        assertEquals("Hermes", result.hits[1].authorLabel)
    }

    @Test
    fun capsAtTheLimit() {
        val items = listOf(bubble("a1", "x ".repeat(20)))
        val result = search(items, "x", cap = 5)
        assertEquals(5, result.matches.size)
        assertTrue(result.capped)
        assertFalse(search(items, "x").capped)
    }

    @Test
    fun blankQueriesAreEmpty() {
        assertEquals(ConversationSearchResult.Empty, search(listOf(bubble("a1", "text")), "   "))
    }

    @Test
    fun nextMatchIndexWraps() {
        assertEquals(1, nextMatchIndex(0, 3, forward = true))
        assertEquals(0, nextMatchIndex(2, 3, forward = true))
        assertEquals(2, nextMatchIndex(0, 3, forward = false))
        assertEquals(0, nextMatchIndex(-1, 3, forward = true))
        assertEquals(2, nextMatchIndex(-1, 3, forward = false))
        assertEquals(-1, nextMatchIndex(0, 0, forward = true))
    }

    @Test
    fun reconcileKeepsTheKeyAfterInsertionAndClampsAfterRemoval() {
        val before = search(listOf(bubble("a1", "hit"), bubble("a2", "hit")), "hit")
        val current = before.matches[1].key
        val inserted = search(listOf(bubble("a0", "hit"), bubble("a1", "hit"), bubble("a2", "hit")), "hit")
        assertEquals(2, reconcileCurrentMatch(current, inserted, previousIndex = 1))
        val sameBubbleChanged = search(listOf(bubble("a1", "hit"), bubble("a2", "a hit")), "hit")
        assertEquals(1, reconcileCurrentMatch(current, sameBubbleChanged, previousIndex = 1))
        val removed = search(listOf(bubble("a1", "hit")), "hit")
        assertEquals(0, reconcileCurrentMatch(current, removed, previousIndex = 1))
        assertEquals(-1, reconcileCurrentMatch(current, ConversationSearchResult.Empty, previousIndex = 1))
    }

    @Test
    fun lazyIndexAccountsForTheBannerPlaceholderAndRunActivity() {
        val items = listOf(bubble("u1", "q", user = true, messageId = 7), bubble("a2", "r"))
        assertEquals(1, chatTimelineLazyIndex(items, "u1", hasNoAgentPlaceholder = false))
        assertEquals(2, chatTimelineLazyIndex(items, "a2", hasNoAgentPlaceholder = false))
        assertNull(chatTimelineLazyIndex(items, "a2", hasNoAgentPlaceholder = true))
        assertNull(chatTimelineLazyIndex(items, "missing", hasNoAgentPlaceholder = false))
        val withRun = items.withRunActivity(
            RunActivityUiState(stableId = "r1", messageId = 7, phase = RunPhaseUi.RUNNING, headline = "Working", startedAt = 0, updatedAt = 0)
        )
        assertEquals(3, chatTimelineLazyIndex(withRun, "a2", hasNoAgentPlaceholder = false))
    }

    @Test
    fun snippetWindowsAroundTheMatchNearBoundaries() {
        val (start, startRanges) = snippetAround("health check passed", listOf(0..5))
        assertEquals("health check passed", start)
        assertEquals(listOf(0..5), startRanges)

        val long = "a ".repeat(60) + "needle" + " b".repeat(60)
        val (snippet, ranges) = snippetAround(long, listOf(120..125))
        assertTrue(snippet.startsWith("…"))
        assertTrue(snippet.endsWith("…"))
        assertEquals("needle", snippet.substring(ranges.single().first, ranges.single().last + 1))

        val (multiline, _) = snippetAround("line one\nline two", listOf(5..7))
        assertFalse(multiline.contains('\n'))
    }

    @Test
    fun highlightsGroupByBlockAndFlagTheCurrentMatch() {
        val result = search(listOf(bubble("a1", "gateway\n\ngateway gateway")), "gateway")
        assertEquals(mapOf(0 to listOf(0 until 7), 1 to listOf(0 until 7, 8 until 15)), result.highlightsFor("a1"))
        val highlights = result.blockHighlights(result.matches[2]).getValue("a1")
        assertEquals(listOf(false, true), highlights.getValue(1).map { it.isCurrent })
    }
}
