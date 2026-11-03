package com.universal.messenger.conversations

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.db.ChatDao
import com.universal.messenger.db.UniversalMessengerDatabase
import com.universal.messenger.prefs.GatewayConnectionConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T4-F3: Room → widget state mapping on an in-memory database. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ConversationSurfaceRepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: UniversalMessengerDatabase
    private val config = MutableStateFlow(GatewayConnectionConfig(baseUrlOverride = "https://a.example.test", apiKeyOverride = "a"))
    private val resolver = ActiveGatewayResolver(config, defaultBaseUrl = "", defaultApiKey = "")
    private val previews = MutableStateFlow(true)
    private lateinit var repository: ConversationSurfaceRepository
    private lateinit var gatewayA: String

    @Before
    fun setUp() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(context, UniversalMessengerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        gatewayA = requireNotNull(resolver.current()).configId
        repository = ConversationSurfaceRepository(resolver, { database.chatDao() }, previews)
    }

    @After
    fun tearDown() = database.close()

    private suspend fun awaitState(predicate: (WidgetState) -> Boolean): WidgetState =
        withTimeout(5_000) { repository.widgetState().first(predicate) }

    private suspend fun ChatDao.seed(gateway: String, sessions: Int, now: Long = 1_000_000L) {
        insertAgent(AgentEntity(gateway, "hermes", "Hermes", "", "Agent", "https://gw/hermes"))
        repeat(sessions) { index ->
            upsertSession(
                AgentSessionEntity(
                    gateway, "hermes", "s$index", "Chat $index",
                    summary = "```kotlin\nval x = 1\n```\nDone $index",
                    lastActivityAt = now + index,
                    pinned = index == 0,
                    archived = index == 1
                )
            )
        }
    }

    @Test
    fun noAgentsIsNotConnectedAndAgentsWithoutChatsIsEmpty() = runBlocking {
        assertEquals(WidgetState.NotConnected, awaitState { it == WidgetState.NotConnected })
        val dao = database.chatDao()
        dao.insertAgent(AgentEntity(gatewayA, "hermes", "Hermes", "", "Agent", "https://gw/hermes"))
        assertEquals(WidgetState.Empty, awaitState { it == WidgetState.Empty })
    }

    @Test
    fun contentIsPinnedFirstExcludesArchivedAndCapsAtTen() = runBlocking {
        database.chatDao().seed(gatewayA, sessions = 14)
        val content = awaitState { it is WidgetState.Content } as WidgetState.Content
        assertEquals(ConversationSurfaceRepository.MAX_ROWS, content.rows.size)
        assertEquals("s0", content.rows.first().key.sessionId)
        assertTrue(content.rows.first().pinned)
        assertTrue(content.rows.none { it.key.sessionId == "s1" })
        assertEquals("s13", content.rows[1].key.sessionId)
        assertEquals("Done 13", content.rows[1].preview)
        assertEquals(gatewayA, content.rows.first().key.gatewayConfigId)
        assertTrue(content.showPreviews)

        previews.value = false
        val hidden = awaitState { it is WidgetState.Content && !it.showPreviews } as WidgetState.Content
        assertEquals(10, hidden.rows.size)
    }

    @Test
    fun reKeysWhenTheGatewayChanges() = runBlocking {
        database.chatDao().seed(gatewayA, sessions = 3)
        awaitState { it is WidgetState.Content }
        config.value = GatewayConnectionConfig(baseUrlOverride = "https://b.example.test", apiKeyOverride = "b")
        assertEquals(WidgetState.NotConnected, awaitState { it == WidgetState.NotConnected })
        val gatewayB = requireNotNull(resolver.current()).configId
        database.chatDao().seed(gatewayB, sessions = 1)
        val content = awaitState { it is WidgetState.Content } as WidgetState.Content
        assertEquals(listOf(gatewayB), content.rows.map { it.key.gatewayConfigId })
    }

    @Test
    fun failuresBecomeTheErrorState() = runBlocking {
        val failing: Flow<Boolean> = flow { throw IllegalStateException("datastore") }
        val broken = ConversationSurfaceRepository(resolver, { database.chatDao() }, failing)
        assertEquals(WidgetState.Error, withTimeout(5_000) { broken.widgetState().first() })
    }

    @Test
    fun previewSanitisingDropsFencesAndCaps() {
        assertEquals("Done", ConversationSurfaceRepository.sanitizePreview("```bash\nls -la\n```\n\nDone"))
        assertEquals("ls -la", ConversationSurfaceRepository.sanitizePreview("```bash\nls -la\n```"))
        assertEquals("Plain", ConversationSurfaceRepository.sanitizePreview("  Plain  \nsecond"))
        assertEquals(120, ConversationSurfaceRepository.sanitizePreview("x".repeat(500)).length)
    }
}
