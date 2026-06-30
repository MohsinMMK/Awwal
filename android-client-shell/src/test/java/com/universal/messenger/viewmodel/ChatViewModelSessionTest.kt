package com.universal.messenger.viewmodel

import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.db.ChatDao
import com.universal.messenger.db.ChatMessageEntity
import com.universal.messenger.db.ThoughtEntity
import com.universal.messenger.network.StreamProcessor
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelSessionTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun initCreatesDefaultSessionForSeededAgentWithoutSessions() = runTest {
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Travel agent",
                    endpoint = "http://localhost/hermes"
                )
            )
        )

        val viewModel = createViewModel(dao)
        advanceUntilIdle()
        waitForCondition {
            viewModel.uiState.value.availableSessions.any { session ->
                session.agentId == "hermes" && session.sessionId == "default"
            }
        }

        val state = viewModel.uiState.value
        assertEquals("default", state.activeSessionId)
        assertEquals(1, state.availableSessions.size)
        assertEquals("Hermes", state.availableSessions.single().title)
    }

    @Test
    fun startNewSessionCreatesAndSelectsFreshSession() = runTest {
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Travel agent",
                    endpoint = "http://localhost/hermes"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(
                    agentId = "hermes",
                    sessionId = "default",
                    title = "Hermes",
                    summary = "",
                    createdAt = 10L,
                    lastActivityAt = 10L
                )
            )
        )

        val viewModel = createViewModel(dao)
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.StartNewSession("hermes"))
        advanceUntilIdle()
        waitForCondition { viewModel.uiState.value.availableSessions.size == 2 }

        val state = viewModel.uiState.value
        assertEquals(2, state.availableSessions.size)
        assertTrue(state.activeSessionId.startsWith("session_"))
        assertNotEquals("default", state.activeSessionId)
        assertEquals(
            "New session",
            state.availableSessions.first { it.sessionId == state.activeSessionId }.title
        )
    }

    @Test
    fun removingCurrentSessionFallsBackToNewestRemainingSession() = runTest {
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Travel agent",
                    endpoint = "http://localhost/hermes"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(
                    agentId = "hermes",
                    sessionId = "session_latest",
                    title = "Latest",
                    summary = "",
                    createdAt = 10L,
                    lastActivityAt = 30L
                ),
                AgentSessionEntity(
                    agentId = "hermes",
                    sessionId = "session_old",
                    title = "Old",
                    summary = "",
                    createdAt = 5L,
                    lastActivityAt = 20L
                )
            )
        )

        val viewModel = createViewModel(dao)
        advanceUntilIdle()
        viewModel.handleIntent(ChatIntent.OpenChat("hermes", "session_old"))
        advanceUntilIdle()
        waitForCondition { viewModel.uiState.value.activeSessionId == "session_old" }

        dao.deleteSession("hermes", "session_old")
        advanceUntilIdle()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("session_latest", state.activeSessionId)
        assertTrue(state.availableSessions.any { it.sessionId == "session_latest" })
    }

    private fun createViewModel(chatDao: ChatDao): ChatViewModel {
        val streamProcessor = StreamProcessor(
            client = HttpClient(
                MockEngine { respond("", HttpStatusCode.OK) }
            ),
            json = Json { ignoreUnknownKeys = true },
            useMockStream = true
        )
        return ChatViewModel(
            streamProcessor = streamProcessor,
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
            chatDao = chatDao
        )
    }

    private suspend fun waitForCondition(
        timeoutMillis: Long = 1_000L,
        predicate: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!predicate()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("Timed out waiting for condition.")
            }
            delay(10)
        }
    }
}

private class FakeChatDao(
    initialAgents: List<AgentEntity> = emptyList(),
    initialSessions: List<AgentSessionEntity> = emptyList(),
    initialMessages: List<ChatMessageEntity> = emptyList(),
    initialThoughts: List<ThoughtEntity> = emptyList()
) : ChatDao {
    private val agents = MutableStateFlow(initialAgents)
    private val sessions = MutableStateFlow(initialSessions.sortedWith(sessionComparator))
    private val messages = MutableStateFlow(initialMessages)
    private val thoughts = MutableStateFlow(initialThoughts)

    override fun getMessages(agentId: String, sessionId: String): Flow<List<ChatMessageEntity>> =
        messages.map { allMessages ->
            allMessages
                .filter { it.agentId == agentId && it.sessionId == sessionId }
                .sortedBy { it.timestamp }
        }

    override fun getThoughts(agentId: String, sessionId: String): Flow<List<ThoughtEntity>> =
        thoughts.map { allThoughts ->
            allThoughts
                .filter { it.agentId == agentId && it.sessionId == sessionId }
                .sortedBy { it.timestamp }
        }

    override fun getAgents(): Flow<List<AgentEntity>> = agents

    override fun getSessionsForAgent(agentId: String): Flow<List<AgentSessionEntity>> =
        sessions.map { allSessions ->
            allSessions
                .filter { it.agentId == agentId }
                .sortedWith(sessionComparator)
        }

    override fun getInboxSummaries(): Flow<List<AgentInboxSummary>> = flowOf(emptyList())

    override suspend fun insertAgent(agent: AgentEntity) {
        agents.update { current ->
            (current.filterNot { it.agentId == agent.agentId } + agent)
                .sortedBy { it.agentId }
        }
    }

    override suspend fun insertMessage(message: ChatMessageEntity) {
        messages.update { it + message }
    }

    override suspend fun insertThought(thought: ThoughtEntity) {
        thoughts.update { it + thought }
    }

    override suspend fun upsertSession(session: AgentSessionEntity) {
        sessions.update { current ->
            (current.filterNot { it.agentId == session.agentId && it.sessionId == session.sessionId } + session)
                .sortedWith(sessionComparator)
        }
    }

    override suspend fun updateSessionSummary(
        agentId: String,
        sessionId: String,
        summary: String,
        lastActivityAt: Long
    ) {
        sessions.update { current ->
            current.map { session ->
                if (session.agentId == agentId && session.sessionId == sessionId) {
                    session.copy(summary = summary, lastActivityAt = lastActivityAt)
                } else {
                    session
                }
            }.sortedWith(sessionComparator)
        }
    }

    override suspend fun clearMessagesForSession(agentId: String, sessionId: String) {
        messages.update { current ->
            current.filterNot { it.agentId == agentId && it.sessionId == sessionId }
        }
    }

    override suspend fun clearThoughtsForSession(agentId: String, sessionId: String) {
        thoughts.update { current ->
            current.filterNot { it.agentId == agentId && it.sessionId == sessionId }
        }
    }

    override suspend fun deleteSession(agentId: String, sessionId: String) {
        sessions.update { current ->
            current.filterNot { it.agentId == agentId && it.sessionId == sessionId }
                .sortedWith(sessionComparator)
        }
    }

    override suspend fun clearMessages() {
        messages.value = emptyList()
    }

    override suspend fun clearThoughts() {
        thoughts.value = emptyList()
    }

    companion object {
        private val sessionComparator =
            compareByDescending<AgentSessionEntity> { it.lastActivityAt }
                .thenByDescending { it.createdAt }
    }
}
