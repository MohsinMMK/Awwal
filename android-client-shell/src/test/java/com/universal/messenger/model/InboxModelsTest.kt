package com.universal.messenger.model

import com.universal.messenger.db.AgentInboxSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxModelsTest {
    private fun summary(
        agentId: String,
        sessionId: String,
        title: String,
        preview: String,
        pinned: Boolean = false,
        archived: Boolean = false,
        lastActivityAt: Long = 0L
    ) = AgentInboxSummary(
        agentId = agentId,
        agentName = "Hermes",
        agentDescription = "Agent",
        agentStatus = "connected",
        sessionId = sessionId,
        sessionTitle = title,
        previewText = preview,
        lastActivityAt = lastActivityAt,
        pinned = pinned,
        archived = archived
    )

    @Test
    fun filterHidesArchivedFromAllTab() {
        val filtered = filterInboxSummaries(
            summaries = listOf(
                summary("hermes", "a", "Alpha", "hello"),
                summary("hermes", "b", "Beta", "archived", archived = true)
            ),
            filter = InboxFilter.All,
            query = ""
        )

        assertEquals(1, filtered.size)
        assertEquals("a", filtered.first().sessionId)
    }

    @Test
    fun searchMatchesPreviewText() {
        val filtered = filterInboxSummaries(
            summaries = listOf(
                summary("hermes", "a", "Trip", "flight to LAX"),
                summary("hermes", "b", "Budget", "expense report")
            ),
            filter = InboxFilter.All,
            query = "flight"
        )

        assertEquals(1, filtered.size)
        assertTrue(filtered.first().previewText.contains("flight"))
    }

    @Test
    fun pinnedSortsToTop() {
        val filtered = filterInboxSummaries(
            summaries = listOf(
                summary("hermes", "old", "Old", "one", lastActivityAt = 1L),
                summary("hermes", "pin", "Pinned", "two", pinned = true, lastActivityAt = 0L)
            ),
            filter = InboxFilter.All,
            query = ""
        )

        assertEquals("pin", filtered.first().sessionId)
    }
}