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
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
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
            "New chat",
            state.availableSessions.first { it.sessionId == state.activeSessionId }.title
        )
    }

    @Test
    fun renameSessionTrimsAndPersistsTitle() = runTest {
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Agent",
                    endpoint = "http://localhost/hermes"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(agentId = "hermes", sessionId = "default", title = "Hermes")
            )
        )

        val viewModel = createViewModel(dao)
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.RenameSession("hermes", "default", "  Support thread  "))
        advanceUntilIdle()
        waitForCondition { viewModel.uiState.value.availableSessions.any { it.title == "Support thread" } }

        assertEquals("Support thread", viewModel.uiState.value.availableSessions.single().title)
    }

    @Test
    fun deletingOnlySessionCreatesReplacementDefaultSession() = runTest {
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Agent",
                    endpoint = "http://localhost/hermes"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(agentId = "hermes", sessionId = "only", title = "Only chat")
            ),
            initialMessages = listOf(
                ChatMessageEntity(agentId = "hermes", sessionId = "only", senderType = "USER", textContent = "hi", cardId = null, cardSchema = null, timestamp = 1L)
            ),
            initialThoughts = listOf(
                ThoughtEntity(agentId = "hermes", sessionId = "only", state = "SUCCESS", activity = "old", thought = null, connector = null, timestamp = 1L)
            )
        )

        val viewModel = createViewModel(dao)
        advanceUntilIdle()
        viewModel.handleIntent(ChatIntent.OpenChat("hermes", "only"))
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.DeleteSession("hermes", "only"))
        advanceUntilIdle()
        waitForCondition { viewModel.uiState.value.availableSessions.any { it.sessionId == "default" } }

        val state = viewModel.uiState.value
        assertEquals("default", state.activeSessionId)
        assertEquals(listOf("default"), state.availableSessions.map { it.sessionId })
        assertEquals(emptyList<String>(), dao.messageSessionIds())
        assertEquals(emptyList<String>(), dao.thoughtSessionIds())
    }

    @Test
    fun actionRequestWaitsForExplicitApproval() = runTest {
        var actionCalls = 0
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Agent",
                    endpoint = "http://localhost/hermes"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(agentId = "hermes", sessionId = "default", title = "Hermes")
            )
        )
        val viewModel = createViewModel(dao) { actionCalls++ }
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.RequestActionApproval("archive_email", mapOf("messageId" to "m1")))
        advanceUntilIdle()

        val pending = viewModel.uiState.value.pendingActionApproval
        assertEquals("archive_email", pending?.action)
        assertEquals("m1", pending?.payload?.get("messageId"))
        assertEquals(0, actionCalls)
    }

    @Test
    fun rejectingPendingActionClearsApprovalAndAddsLocalEvent() = runTest {
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Agent",
                    endpoint = "http://localhost/hermes"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(agentId = "hermes", sessionId = "default", title = "Hermes")
            )
        )
        val viewModel = createViewModel(dao)
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.RequestActionApproval("send_email", mapOf("draft" to "d1")))
        viewModel.handleIntent(ChatIntent.RejectPendingAction)
        advanceUntilIdle()
        waitForCondition { viewModel.uiState.value.messages.any { it is ChatMessage.Command } }

        assertEquals(null, viewModel.uiState.value.pendingActionApproval)
        assertEquals(ChatMessage.Command("Rejected action: send_email"), viewModel.uiState.value.messages.single())
    }

    @Test
    fun approvingPendingActionExecutesAgainstGateway() = runTest {
        var actionCalls = 0
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Agent",
                    endpoint = "http://localhost/hermes"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(agentId = "hermes", sessionId = "default", title = "Hermes")
            )
        )
        val viewModel = createViewModel(dao) { actionCalls++ }
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.RequestActionApproval("archive_email", mapOf("messageId" to "m1")))
        assertEquals("archive_email", viewModel.uiState.value.pendingActionApproval?.action)
        advanceUntilIdle()
        assertEquals("archive_email", viewModel.uiState.value.pendingActionApproval?.action)
        viewModel.handleIntent(ChatIntent.ApprovePendingAction)
        advanceUntilIdle()

        waitForCondition { actionCalls == 1 }
        waitForCondition { viewModel.uiState.value.messages.contains(ChatMessage.AgentText("Action complete")) }
        assertEquals(null, viewModel.uiState.value.pendingActionApproval)
    }

    @Test
    fun refreshAuditEventsLoadsGatewayEvents() = runTest {
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Agent",
                    endpoint = "http://localhost/hermes"
                )
            )
        )
        val viewModel = createViewModel(dao)
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.RefreshAuditEvents)
        advanceUntilIdle()
        waitForCondition { viewModel.uiState.value.auditEvents.isNotEmpty() }

        val audit = viewModel.uiState.value.auditEvents.single()
        assertEquals("agent.connected", audit.type)
        assertEquals("hermes", audit.details["agentId"]?.jsonPrimitive?.contentOrNull)
        assertEquals(false, viewModel.uiState.value.auditLogLoading)
        assertEquals(null, viewModel.uiState.value.auditLogError)
    }

    @Test
    fun deleteDevMockAgentsPurgesRelatedRows() = runTest {
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    agentId = "hermes",
                    name = "Hermes mock",
                    avatarUrl = "",
                    description = "Mock",
                    endpoint = "http://10.0.2.2:3000/api/mock-agents/hermes"
                ),
                AgentEntity(
                    agentId = "real-hermes",
                    name = "Hermes real",
                    avatarUrl = "",
                    description = "Real",
                    endpoint = "https://awwal.khanect.com/agents/hermes"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(agentId = "hermes", sessionId = "default", title = "Mock"),
                AgentSessionEntity(agentId = "real-hermes", sessionId = "default", title = "Real")
            ),
            initialMessages = listOf(
                ChatMessageEntity(agentId = "hermes", sessionId = "default", senderType = "USER", textContent = "old", cardId = null, cardSchema = null, timestamp = 1L),
                ChatMessageEntity(agentId = "real-hermes", sessionId = "default", senderType = "USER", textContent = "new", cardId = null, cardSchema = null, timestamp = 2L)
            ),
            initialThoughts = listOf(
                ThoughtEntity(agentId = "hermes", sessionId = "default", state = "SUCCESS", activity = "old", thought = null, connector = null, timestamp = 1L),
                ThoughtEntity(agentId = "real-hermes", sessionId = "default", state = "SUCCESS", activity = "new", thought = null, connector = null, timestamp = 2L)
            )
        )

        dao.deleteDevMockAgents()

        assertEquals(listOf("real-hermes"), dao.agentIds())
        assertEquals(listOf("real-hermes"), dao.sessionAgentIds())
        assertEquals(listOf("real-hermes"), dao.messageAgentIds())
        assertEquals(listOf("real-hermes"), dao.thoughtAgentIds())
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

    private fun createViewModel(
        chatDao: ChatDao,
        onActionCall: () -> Unit = {}
    ): ChatViewModel {
        val streamProcessor = StreamProcessor(
            client = HttpClient(
                MockEngine { request ->
                    if (request.method.value == "POST") {
                        onActionCall()
                        respond(
                            content = """{"text":"Action complete"}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json")
                        )
                    } else if (request.url.encodedPath.endsWith("/api/audit/events")) {
                        respond(
                            content = """{"events":[{"id":"evt_1","type":"agent.connected","timestamp":"2026-01-01T00:00:00.000Z","actor":"127.0.0.1","details":{"agentId":"hermes","token":"[redacted]"}}]}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json")
                        )
                    } else {
                        respond("", HttpStatusCode.OK)
                    }
                }
            ) {
                install(ContentNegotiation) {
                    json(Json { ignoreUnknownKeys = true })
                }
            },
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

    override suspend fun insertMessage(message: ChatMessageEntity): Long {
        val nextId = (messages.value.maxOfOrNull { it.id } ?: 0) + 1
        messages.update { it + message.copy(id = if (message.id == 0) nextId else message.id) }
        return nextId.toLong()
    }

    override suspend fun getMessageById(messageId: Int): ChatMessageEntity? =
        messages.value.firstOrNull { it.id == messageId }

    override suspend fun deleteMessage(messageId: Int) {
        messages.update { current -> current.filterNot { it.id == messageId } }
    }

    override suspend fun getRetryableUserMessages(): List<ChatMessageEntity> = messages.value
        .filter { it.senderType == "USER" && it.deliveryStatus in setOf("failed", "queued") }
        .sortedBy { it.timestamp }

    override suspend fun updateMessageDeliveryStatus(
        messageId: Int,
        status: String,
        timestamp: Long,
        retryIncrement: Int
    ) {
        messages.update { current ->
            current.map { message ->
                if (message.id == messageId) {
                    message.copy(
                        deliveryStatus = status,
                        retryCount = message.retryCount + retryIncrement,
                        timestamp = timestamp
                    )
                } else {
                    message
                }
            }
        }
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

    override suspend fun renameSession(agentId: String, sessionId: String, title: String) {
        sessions.update { current ->
            current.map { session ->
                if (session.agentId == agentId && session.sessionId == sessionId) {
                    session.copy(title = title)
                } else {
                    session
                }
            }.sortedWith(sessionComparator)
        }
    }

    override suspend fun setSessionPinned(agentId: String, sessionId: String, pinned: Boolean) {
        sessions.update { current ->
            current.map { session ->
                if (session.agentId == agentId && session.sessionId == sessionId) {
                    session.copy(pinned = pinned)
                } else {
                    session
                }
            }.sortedWith(sessionComparator)
        }
    }

    override suspend fun setSessionArchived(agentId: String, sessionId: String, archived: Boolean) {
        sessions.update { current ->
            current.map { session ->
                if (session.agentId == agentId && session.sessionId == sessionId) {
                    session.copy(archived = archived)
                } else {
                    session
                }
            }.sortedWith(sessionComparator)
        }
    }

    override suspend fun clearMessages() {
        messages.value = emptyList()
    }

    override suspend fun clearThoughts() {
        thoughts.value = emptyList()
    }

    override suspend fun getDevMockAgentIds(): List<String> = agents.value
        .filter { agent ->
            agent.endpoint.contains("/api/mock-agents/") ||
                agent.endpoint.startsWith("http://10.0.2.2:") ||
                agent.endpoint.startsWith("http://localhost:") ||
                agent.endpoint.startsWith("http://127.0.0.1:")
        }
        .map { it.agentId }

    override suspend fun deleteMessagesForAgents(agentIds: List<String>) {
        messages.update { current -> current.filterNot { it.agentId in agentIds } }
    }

    override suspend fun deleteThoughtsForAgents(agentIds: List<String>) {
        thoughts.update { current -> current.filterNot { it.agentId in agentIds } }
    }

    override suspend fun deleteSessionsForAgents(agentIds: List<String>) {
        sessions.update { current -> current.filterNot { it.agentId in agentIds } }
    }

    override suspend fun deleteAgentsByIds(agentIds: List<String>) {
        agents.update { current -> current.filterNot { it.agentId in agentIds } }
    }

    override suspend fun deleteDevMockAgents() {
        val agentIds = getDevMockAgentIds()
        if (agentIds.isEmpty()) return
        deleteMessagesForAgents(agentIds)
        deleteThoughtsForAgents(agentIds)
        deleteSessionsForAgents(agentIds)
        deleteAgentsByIds(agentIds)
    }

    fun agentIds(): List<String> = agents.value.map { it.agentId }.sorted()

    fun sessionAgentIds(): List<String> = sessions.value.map { it.agentId }.distinct().sorted()

    fun messageAgentIds(): List<String> = messages.value.map { it.agentId }.distinct().sorted()

    fun thoughtAgentIds(): List<String> = thoughts.value.map { it.agentId }.distinct().sorted()

    fun messageSessionIds(): List<String> = messages.value.map { it.sessionId }.distinct().sorted()

    fun thoughtSessionIds(): List<String> = thoughts.value.map { it.sessionId }.distinct().sorted()

    companion object {
        private val sessionComparator =
            compareByDescending<AgentSessionEntity> { it.lastActivityAt }
                .thenByDescending { it.createdAt }
    }
}
