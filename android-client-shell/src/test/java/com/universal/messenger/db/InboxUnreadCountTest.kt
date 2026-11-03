package com.universal.messenger.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T4-F1: real unread counts (AGENT rows after `lastReadAt`) on an in-memory Room database. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class InboxUnreadCountTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: UniversalMessengerDatabase
    private val dao get() = database.chatDao()
    private val gw = TEST_GATEWAY_CONFIG_ID

    @Before
    fun setUp() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(context, UniversalMessengerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao.insertAgent(AgentEntity(gw, "hermes", "Hermes", "", "Agent", "https://gw/hermes"))
        dao.upsertSession(AgentSessionEntity(gw, "hermes", "s1", "Deploy", lastActivityAt = 100, lastReadAt = 100))
    }

    @After
    fun tearDown() = database.close()

    private suspend fun insert(sender: String, timestamp: Long, text: String = "m$timestamp"): Long =
        dao.insertMessage(
            ChatMessageEntity(
                gatewayConfigId = gw, agentId = "hermes", sessionId = "s1", senderType = sender,
                textContent = text, cardId = null, cardSchema = null, timestamp = timestamp
            )
        )

    private suspend fun unread(): Int = dao.getInboxSummaries(gw).first().single().unreadCount

    @Test
    fun countsOnlyAgentMessagesAfterLastReadAt() = runBlocking {
        insert("AGENT", 90)
        insert("AGENT", 100)
        insert("USER", 150)
        insert("UI", 160)
        insert("AGENT", 170)
        insert("AGENT", 180)
        assertEquals(2, unread())

        assertEquals(1, dao.markSessionRead(gw, "hermes", "s1", 175))
        assertEquals(1, unread())
        dao.markSessionRead(gw, "hermes", "s1", 1_000)
        assertEquals(0, unread())
    }

    @Test
    fun markSessionReadIsMonotonic() = runBlocking {
        dao.markSessionRead(gw, "hermes", "s1", 500)
        dao.markSessionRead(gw, "hermes", "s1", 200)
        assertEquals(500L, dao.getSession(gw, "hermes", "s1")?.lastReadAt)
        assertEquals(0, dao.markSessionRead(gw, "hermes", "missing", 900))
    }

    @Test
    fun unreadCountIsGatewayScoped() = runBlocking {
        val other = "f".repeat(64)
        dao.insertAgent(AgentEntity(other, "hermes", "Hermes", "", "Agent", "https://other/hermes"))
        dao.upsertSession(AgentSessionEntity(other, "hermes", "s1", "Other", lastActivityAt = 0, lastReadAt = 0))
        insert("AGENT", 300)
        assertEquals(1, unread())
        assertEquals(0, dao.getInboxSummaries(other).first().single().unreadCount)
    }

    @Test
    fun truncatingAConversationKeepsTheReadMarker() = runBlocking {
        insert("AGENT", 200)
        val userId = insert("USER", 300)
        insert("AGENT", 400)
        dao.markSessionRead(gw, "hermes", "s1", 250)
        assertEquals(1, unread())
        // T3 rewind removes the last turn; lastReadAt must survive it.
        dao.truncateConversationFrom(gw, "hermes", "s1", 300, userId.toInt())
        assertEquals(250L, dao.getSession(gw, "hermes", "s1")?.lastReadAt)
        assertEquals(0, unread())
    }

    @Test
    fun recentTextMessagesAreNewestFirstAndSkipCards() = runBlocking {
        insert("AGENT", 10, "a")
        insert("USER", 20, "b")
        dao.insertMessage(
            ChatMessageEntity(
                gatewayConfigId = gw, agentId = "hermes", sessionId = "s1", senderType = "UI",
                textContent = null, cardId = "c", cardSchema = "{}", timestamp = 30
            )
        )
        insert("AGENT", 40, "c")
        val rows = dao.getRecentTextMessages(gw, "hermes", "s1", 2)
        assertEquals(listOf("c", "b"), rows.map { it.textContent })
    }
}
