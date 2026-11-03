package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.db.AgentRunEntity
import com.universal.messenger.db.ChatDao
import com.universal.messenger.db.ChatMessageEntity
import com.universal.messenger.db.ThoughtEntity
import com.universal.messenger.db.LEGACY_GATEWAY_CONFIG_ID
import com.universal.messenger.model.AgentFrame
import com.universal.messenger.model.FrameType
import com.universal.messenger.network.SseConnectionEnd
import com.universal.messenger.network.SseConnector
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.StreamSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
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
    fun legacyHermesSendCreatesCanonicalRemoteSessionBeforePersistingPrompt() = runTest {
        val dao = FakeChatDao(
            initialAgents = listOf(nativeHermesAgent()),
            initialSessions = listOf(
                AgentSessionEntity(
                    agentId = "hermes",
                    sessionId = "legacy-local",
                    title = "Legacy local"
                )
            )
        )
        val processor = nativeSessionProcessor { request ->
            when {
                request.url.encodedPath.endsWith("/sessions") && request.method.value == "GET" ->
                    """{"sessions":[]}"""
                request.url.encodedPath.endsWith("/sessions") && request.method.value == "POST" ->
                    """{"session":{"agentId":"hermes","sessionId":"stored-new","title":"New chat","source":"awwal","isRemote":true,"canDelete":false}}"""
                request.url.encodedPath.endsWith("/commands") -> """{"agentId":"hermes","commands":[]}"""
                request.url.encodedPath == "/api/agents" ->
                    """{"agents":[{"agentId":"hermes","name":"Hermes","endpoint":"http://localhost/hermes","capabilities":["chat","commands","sessions"],"runtimeCapabilities":{"streaming":true,"commands":true,"sessions":true}}]}"""
                else -> """{"hermes":{"bridgeReady":true},"agents":[{"agentId":"hermes","name":"Hermes","endpoint":"http://localhost/hermes","capabilities":["chat","commands","sessions"],"runtimeCapabilities":{"streaming":true,"commands":true,"sessions":true}}]}"""
            }
        }
        val viewModel = createViewModel(dao, streamProcessor = processor)
        advanceUntilIdle()
        viewModel.handleIntent(ChatIntent.OpenChat("hermes", "legacy-local"))
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.SendMessage("hello canonical session"))
        advanceUntilIdle()
        waitForCondition(timeoutMillis = 2_000) {
            dao.messagesSnapshot().any { it.senderType == "USER" } || viewModel.uiState.value.error != null
        }

        assertTrue(
            "Expected a persisted user message, state=${viewModel.uiState.value}",
            dao.messagesSnapshot().any { it.senderType == "USER" }
        )
        val user = dao.messagesSnapshot().first { it.senderType == "USER" }
        assertEquals("stored-new", user.sessionId)
        assertEquals("stored-new", viewModel.uiState.value.activeSessionId)
        assertTrue(viewModel.uiState.value.availableSessions.any { it.sessionId == "legacy-local" })
    }

    @Test
    fun remoteHistoryLinksLocallyStreamedTurnWithoutDuplicatingMessages() = runTest {
        val remoteSession = com.universal.messenger.db.AgentSessionEntity(
            gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
            agentId = "hermes",
            sessionId = "stored-existing",
            title = "External thread",
            source = "telegram",
            isRemote = true,
            canDelete = false
        )
        val dao = FakeChatDao(
            initialAgents = listOf(nativeHermesAgent()),
            initialSessions = listOf(remoteSession),
            initialMessages = listOf(
                ChatMessageEntity(id = 1, sessionId = "stored-existing", senderType = "USER", textContent = "hello", cardId = null, cardSchema = null, timestamp = 10),
                ChatMessageEntity(id = 2, sessionId = "stored-existing", senderType = "AGENT", textContent = "hi there", cardId = null, cardSchema = null, timestamp = 20)
            )
        )
        val processor = nativeSessionProcessor { request ->
            when {
                request.url.encodedPath.endsWith("/sessions") && request.method.value == "GET" ->
                    """{"sessions":[{"agentId":"hermes","sessionId":"stored-existing","title":"External thread","source":"telegram","messageCount":2,"isRemote":true,"canDelete":false}]}"""
                request.url.encodedPath.endsWith("/activate") ->
                    """{"session":{"agentId":"hermes","sessionId":"stored-existing","title":"External thread","source":"telegram","messageCount":2,"isRemote":true,"canDelete":false}}"""
                request.url.encodedPath.endsWith("/messages") ->
                    """{"sessionId":"stored-existing","messages":[{"id":"remote-user","role":"user","text":"hello","createdAt":"2026-01-01T00:00:00Z"},{"id":"remote-agent","role":"assistant","text":"hi there","createdAt":"2026-01-01T00:00:01Z"}],"hasMore":false}"""
                request.url.encodedPath.endsWith("/commands") -> """{"agentId":"hermes","commands":[]}"""
                request.url.encodedPath == "/api/agents" ->
                    """{"agents":[{"agentId":"hermes","name":"Hermes","endpoint":"http://localhost/hermes","capabilities":["chat","commands","sessions"],"runtimeCapabilities":{"streaming":true,"commands":true,"sessions":true}}]}"""
                else -> """{"hermes":{"bridgeReady":true},"agents":[{"agentId":"hermes","name":"Hermes","endpoint":"http://localhost/hermes","capabilities":["chat","commands","sessions"],"runtimeCapabilities":{"streaming":true,"commands":true,"sessions":true}}]}"""
            }
        }
        val viewModel = createViewModel(dao, streamProcessor = processor)
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.OpenChat("hermes", "stored-existing"))
        advanceUntilIdle()
        waitForCondition(timeoutMillis = 5_000) {
            val syncedMessages = dao.messagesSnapshot().filter { it.sessionId == "stored-existing" }
            syncedMessages.size == 2 && syncedMessages.all { it.remoteMessageId != null }
        }

        val messages = dao.messagesSnapshot().filter { it.sessionId == "stored-existing" }
        assertEquals(2, messages.size)
        assertEquals(setOf("remote-user", "remote-agent"), messages.mapNotNull { it.remoteMessageId }.toSet())
    }

    @Test
    fun requiredUpdateBlocksNewRunBeforeGatewaySubmission() = runTest {
        val viewModel = createViewModel(
            chatDao = FakeChatDao(),
            newRunBlockReason = { "Update Awwal before starting another agent run." }
        )

        viewModel.handleIntent(ChatIntent.SendMessage("hello"))
        advanceUntilIdle()

        assertEquals("Update Awwal before starting another agent run.", viewModel.uiState.value.error)
    }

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
    fun composerDraftsSurviveChatDestinationReplacementByConversationKey() = runTest {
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
                AgentSessionEntity(agentId = "hermes", sessionId = "first", title = "First"),
                AgentSessionEntity(agentId = "hermes", sessionId = "second", title = "Second")
            )
        )
        val viewModel = createViewModel(dao)
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.OpenChat("hermes", "first"))
        viewModel.handleIntent(ChatIntent.UpdateComposerDraft("hermes", "first", "draft one"))
        viewModel.handleIntent(ChatIntent.OpenChat("hermes", "second"))
        viewModel.handleIntent(ChatIntent.UpdateComposerDraft("hermes", "second", "draft two"))
        viewModel.handleIntent(ChatIntent.OpenChat("hermes", "first"))
        advanceUntilIdle()

        assertEquals(
            "draft one",
            viewModel.uiState.value.composerDrafts[conversationDraftKey("hermes", "first")]
        )
        assertEquals(
            "draft two",
            viewModel.uiState.value.composerDrafts[conversationDraftKey("hermes", "second")]
        )
    }

    @Test
    fun lateComposerCallbackCannotOverwriteTheNewConversationDraft() = runTest {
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
                AgentSessionEntity(agentId = "hermes", sessionId = "first", title = "First"),
                AgentSessionEntity(agentId = "hermes", sessionId = "second", title = "Second")
            )
        )
        val viewModel = createViewModel(dao)
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.OpenChat("hermes", "first"))
        viewModel.handleIntent(ChatIntent.OpenChat("hermes", "second"))
        viewModel.handleIntent(ChatIntent.UpdateComposerDraft("hermes", "first", "late first draft"))
        viewModel.handleIntent(ChatIntent.UpdateComposerDraft("hermes", "second", "current draft"))
        advanceUntilIdle()

        assertEquals(
            "late first draft",
            viewModel.uiState.value.composerDrafts[conversationDraftKey("hermes", "first")]
        )
        assertEquals(
            "current draft",
            viewModel.uiState.value.composerDrafts[conversationDraftKey("hermes", "second")]
        )
    }

    @Test
    fun retryingFailedMessagePreservesTheCurrentComposerDraft() = runTest {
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
            ),
            initialMessages = listOf(
                ChatMessageEntity(
                    id = 7,
                    agentId = "hermes",
                    sessionId = "default",
                    senderType = "USER",
                    textContent = "retry this",
                    cardId = null,
                    cardSchema = null,
                    timestamp = 1L,
                    deliveryStatus = "failed"
                )
            )
        )
        val viewModel = createViewModel(dao)
        advanceUntilIdle()
        viewModel.handleIntent(
            ChatIntent.UpdateComposerDraft("hermes", "default", "keep my new draft")
        )

        viewModel.handleIntent(ChatIntent.RetryMessage(7))
        advanceUntilIdle()

        assertEquals(
            "keep my new draft",
            viewModel.uiState.value.composerDrafts[conversationDraftKey("hermes", "default")]
        )
    }

    @Test
    fun switchingGatewayBlocksQueuedMessagesFromAutomaticResend() = runTest {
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
            ),
            initialMessages = listOf(
                ChatMessageEntity(
                    id = 12,
                    agentId = "hermes",
                    sessionId = "default",
                    senderType = "USER",
                    textContent = "private queued prompt",
                    cardId = null,
                    cardSchema = null,
                    timestamp = 1L,
                    deliveryStatus = "queued"
                )
            )
        )
        val viewModel = createViewModel(dao)
        advanceUntilIdle()

        viewModel.handleIntent(
            ChatIntent.UpdateGatewayCredentials("http://127.0.0.1:3001", "")
        )
        advanceUntilIdle()

        assertEquals(
            "gateway_changed",
            dao.messagesSnapshot().single { it.id == 12 }.deliveryStatus
        )
        assertTrue(dao.getRetryableUserMessages(TEST_GATEWAY_CONFIG_ID).none { it.id == 12 })
    }

    @Test
    fun switchingFromGatewayAToBAndBackRestoresOnlyGatewayAHistory() = runTest {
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
            ),
            initialMessages = listOf(
                ChatMessageEntity(
                    id = 13,
                    agentId = "hermes",
                    sessionId = "default",
                    senderType = "AGENT",
                    textContent = "Only gateway A can see this",
                    cardId = null,
                    cardSchema = null,
                    timestamp = 2L
                )
            )
        )
        val viewModel = createViewModel(dao)
        waitForCondition {
            viewModel.uiState.value.messages.any {
                it is ChatMessage.AgentText && it.text == "Only gateway A can see this"
            }
        }

        viewModel.handleIntent(
            ChatIntent.UpdateGatewayCredentials("http://127.0.0.1:3001", "")
        )
        waitForCondition { viewModel.uiState.value.messages.isEmpty() }

        viewModel.handleIntent(
            ChatIntent.UpdateGatewayCredentials("http://10.0.2.2:3000", "")
        )
        waitForCondition {
            viewModel.uiState.value.messages.any {
                it is ChatMessage.AgentText && it.text == "Only gateway A can see this"
            }
        }
    }

    @Test
    fun stoppingWhileFinalResponsePersistsDoesNotDuplicateAssistantMessage() = runTest {
        val dao = GatedAssistantInsertChatDao(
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

        viewModel.handleIntent(ChatIntent.SendMessage("hello"))
        runCurrent()
        withTimeout(1_000) { dao.assistantInsertStarted.await() }

        viewModel.handleIntent(ChatIntent.CancelStreaming)
        dao.allowAssistantInsert.complete(Unit)
        advanceUntilIdle()

        assertEquals(
            1,
            dao.messagesSnapshot().count { it.senderType == "AGENT" }
        )
    }

    @Test
    fun cancellationAfterUserInsertCommitRecoversTheDeliveryAsQueuedWork() = runTest {
        val dao = CommitThenSuspendUserInsertChatDao(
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
        val scheduled = mutableListOf<Int>()
        val viewModel = createViewModel(
            chatDao = dao,
            retryScheduler = { messageId, _, _ -> scheduled += messageId }
        )
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.SendMessage("survive cancellation"))
        runCurrent()
        withTimeout(1_000) { dao.userInsertCommitted.await() }

        viewModel.handleIntent(ChatIntent.CancelStreaming)
        advanceUntilIdle()

        val message = dao.messagesSnapshot().single { it.senderType == "USER" }
        assertEquals("queued", message.deliveryStatus)
        assertEquals(1, message.retryCount)
        assertEquals(listOf(message.id), scheduled)
    }

    @Test
    fun alreadyHandledRequestIsMarkedDeliveredAndNeverRequeued() = runTest {
        // T1 answers a fresh POST that reuses a clientRequestId it already ran with 204
        // expired/gap. Requeueing would loop on the same 204 and later run the prompt twice.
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
        val json = Json { ignoreUnknownKeys = true }
        var connects = 0
        val processor = StreamProcessor(
            client = HttpClient(MockEngine { respond("", HttpStatusCode.OK) }) {
                install(ContentNegotiation) { json(json) }
            },
            json = json,
            resumableConnectorFactory = { _, _ ->
                SseConnector { _, _ ->
                    connects++
                    SseConnectionEnd.NoContent("expired")
                }
            }
        )
        val scheduled = mutableListOf<Int>()
        val viewModel = createViewModel(
            chatDao = dao,
            retryScheduler = { messageId, _, _ -> scheduled += messageId },
            streamProcessor = processor
        )
        advanceUntilIdle()

        viewModel.handleIntent(ChatIntent.SendMessage("run me once"))
        advanceUntilIdle()

        val message = dao.messagesSnapshot().single { it.senderType == "USER" }
        assertEquals("delivered, not queued", "sent", message.deliveryStatus)
        assertEquals(0, message.retryCount)
        assertTrue("no retry work is scheduled", scheduled.isEmpty())
        assertEquals(1, connects)
        val run = dao.runsSnapshot().single()
        assertEquals("FAILED", run.phase)
        assertEquals(ConnectionMessages.English.requestAlreadyHandled(), run.terminalError)
        assertEquals(ConnectionMessages.English.requestAlreadyHandled(), viewModel.uiState.value.error)
    }

    @Test
    fun reopeningCompletedChatDoesNotPersistTheFinalResponseTwice() = runTest {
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

        viewModel.handleIntent(ChatIntent.SendMessage("hello"))
        advanceUntilIdle()
        waitForCondition {
            viewModel.uiState.value.messages.any { it is ChatMessage.AgentText }
        }
        val beforeReopen = viewModel.uiState.value.messages.count { it is ChatMessage.AgentText }

        viewModel.handleIntent(ChatIntent.OpenChat("hermes", "default"))
        advanceUntilIdle()

        val afterReopen = viewModel.uiState.value.messages.count { it is ChatMessage.AgentText }
        assertEquals(beforeReopen, afterReopen)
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
        val rejection = viewModel.uiState.value.messages.single()
        assertTrue(rejection is ChatMessage.Command && rejection.text == "Rejected action: send_email")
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
        waitForCondition {
            viewModel.uiState.value.messages.any {
                it is ChatMessage.AgentText && it.text == "Action complete"
            }
        }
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

        dao.deleteDevMockAgents(TEST_GATEWAY_CONFIG_ID)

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

        dao.deleteSession(TEST_GATEWAY_CONFIG_ID, "hermes", "session_old")
        advanceUntilIdle()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("session_latest", state.activeSessionId)
        assertTrue(state.availableSessions.any { it.sessionId == "session_latest" })
    }

    private fun nativeHermesAgent(): AgentEntity = AgentEntity(
        agentId = "hermes",
        name = "Hermes",
        avatarUrl = "",
        description = "Native Hermes",
        endpoint = "http://localhost/hermes",
        runtimeCapabilitiesJson = """{"streaming":true,"commands":true,"sessions":true}"""
    )

    private fun nativeSessionProcessor(
        responseBody: (io.ktor.client.request.HttpRequestData) -> String
    ): StreamProcessor {
        val json = Json { ignoreUnknownKeys = true }
        val client = HttpClient(MockEngine { request ->
            respond(
                content = responseBody(request),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }) {
            install(ContentNegotiation) { json(json) }
        }
        return StreamProcessor(client = client, json = json)
    }

    private fun createViewModel(
        chatDao: ChatDao,
        retryScheduler: ((messageId: Int, gatewayBaseUrl: String, gatewayConfigId: String) -> Unit)? = null,
        newRunBlockReason: () -> String? = { null },
        streamProcessor: StreamProcessor? = null,
        onActionCall: () -> Unit = {}
    ): ChatViewModel {
        val resolvedStreamProcessor = streamProcessor ?: StreamProcessor(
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
            streamSourceFactory = { _, _, _, _, _ ->
                StreamSource {
                    flowOf(
                        AgentFrame(
                            type = FrameType.TEXT_FRAME,
                            timestamp = "2026-01-01T00:00:00.000Z",
                            payload = buildJsonObject {
                                put("text", "Hello from the test agent.")
                                put("delta", false)
                                put("final", true)
                            }
                        )
                    )
                }
            },
        )
        return mainDispatcherRule.track(ChatViewModel(
            streamProcessor = resolvedStreamProcessor,
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
            chatDao = chatDao,
            retryScheduler = retryScheduler,
            newRunBlockReason = newRunBlockReason
        ))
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

internal open class FakeChatDao(
    initialAgents: List<AgentEntity> = emptyList(),
    initialSessions: List<AgentSessionEntity> = emptyList(),
    initialMessages: List<ChatMessageEntity> = emptyList(),
    initialThoughts: List<ThoughtEntity> = emptyList()
) : ChatDao {
    private val agents = MutableStateFlow(initialAgents)
    private val sessions = MutableStateFlow(initialSessions.sortedWith(sessionComparator))
    private val messages = MutableStateFlow(initialMessages)
    private val thoughts = MutableStateFlow(initialThoughts)
    private val runs = MutableStateFlow<List<AgentRunEntity>>(emptyList())

    override fun getMessages(gatewayConfigId: String, agentId: String, sessionId: String): Flow<List<ChatMessageEntity>> =
        messages.map { allMessages ->
            allMessages
                .filter { it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId }
                .sortedBy { it.timestamp }
        }

    override fun getThoughts(gatewayConfigId: String, agentId: String, sessionId: String): Flow<List<ThoughtEntity>> =
        thoughts.map { allThoughts ->
            allThoughts
                .filter { it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId }
                .sortedBy { it.timestamp }
        }

    override fun observeLatestAgentRun(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String
    ): Flow<AgentRunEntity?> = runs.map { allRuns ->
        allRuns
            .filter {
                it.gatewayConfigId == gatewayConfigId &&
                    it.agentId == agentId &&
                    it.sessionId == sessionId
            }
            .maxWithOrNull(compareBy<AgentRunEntity> { it.startedAt }.thenBy { it.updatedAt })
    }

    override fun getAgents(gatewayConfigId: String): Flow<List<AgentEntity>> =
        agents.map { current -> current.filter { it.gatewayConfigId == gatewayConfigId } }

    override fun getSessionsForAgent(gatewayConfigId: String, agentId: String): Flow<List<AgentSessionEntity>> =
        sessions.map { allSessions ->
            allSessions
                .filter { it.gatewayConfigId == gatewayConfigId && it.agentId == agentId }
                .sortedWith(sessionComparator)
        }

    override suspend fun getSession(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String
    ): AgentSessionEntity? = sessions.value.firstOrNull {
        it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId
    }

    override fun getInboxSummaries(gatewayConfigId: String): Flow<List<AgentInboxSummary>> = flowOf(emptyList())

    /** T4-F1: every markSessionRead call, in order. */
    val markReadCalls = mutableListOf<Triple<String, String, Long>>()

    override suspend fun markSessionRead(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        readAt: Long
    ): Int {
        markReadCalls += Triple(agentId, sessionId, readAt)
        var updated = 0
        sessions.update { current ->
            current.map {
                if (it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId) {
                    updated = 1
                    it.copy(lastReadAt = maxOf(it.lastReadAt, readAt))
                } else {
                    it
                }
            }
        }
        return updated
    }

    override suspend fun getRecentTextMessages(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        limit: Int
    ): List<ChatMessageEntity> = messages.value
        .filter {
            it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId &&
                it.senderType in setOf("USER", "AGENT") && it.textContent != null
        }
        .sortedWith(compareByDescending<ChatMessageEntity> { it.timestamp }.thenByDescending { it.id })
        .take(limit)

    override suspend fun insertAgent(agent: AgentEntity) {
        agents.update { current ->
            (current.filterNot {
                it.gatewayConfigId == agent.gatewayConfigId && it.agentId == agent.agentId
            } + agent)
                .sortedBy { it.agentId }
        }
    }

    override suspend fun insertMessage(message: ChatMessageEntity): Long {
        val nextId = (messages.value.maxOfOrNull { it.id } ?: 0) + 1
        messages.update { it + message.copy(id = if (message.id == 0) nextId else message.id) }
        return nextId.toLong()
    }

    override suspend fun insertRemoteMessages(messages: List<ChatMessageEntity>): List<Long> =
        messages.map { message ->
            val duplicate = message.remoteMessageId?.let { remoteId ->
                this.messages.value.any {
                    it.gatewayConfigId == message.gatewayConfigId &&
                        it.agentId == message.agentId &&
                        it.sessionId == message.sessionId &&
                        it.remoteMessageId == remoteId
                }
            } == true
            if (duplicate) -1L else insertMessage(message)
        }

    override suspend fun insertAgentRun(run: AgentRunEntity) {
        check(runs.value.none { it.localRunId == run.localRunId || it.messageId == run.messageId })
        runs.update { it + run }
    }

    override suspend fun getAgentRunForMessage(messageId: Int, gatewayConfigId: String): AgentRunEntity? =
        runs.value.firstOrNull { it.messageId == messageId && it.gatewayConfigId == gatewayConfigId }

    override suspend fun getRecoverableAgentRuns(gatewayConfigId: String): List<AgentRunEntity> =
        runs.value.filter {
            it.gatewayConfigId == gatewayConfigId && it.runId != null &&
                it.phase in setOf("RUNNING", "WAITING_APPROVAL", "RECONNECTING")
        }.sortedBy { it.updatedAt }

    override suspend fun restartAgentRun(localRunId: String, timestamp: Long): Int {
        var updated = 0
        runs.update { rows ->
            rows.map { row ->
                if (row.localRunId == localRunId && row.phase in setOf("FAILED", "SUBMITTING")) {
                    updated++
                    row.copy(
                        runId = null,
                        phase = "SUBMITTING",
                        startedAt = timestamp,
                        updatedAt = timestamp,
                        completedAt = null,
                        currentActivity = "Submitting to agent",
                        activityStepsJson = "[]",
                        partialResponse = "",
                        terminalError = null
                    )
                } else row
            }
        }
        return updated
    }

    override suspend fun updateAgentRunProgress(
        localRunId: String,
        runId: String?,
        phase: String,
        currentActivity: String?,
        activityStepsJson: String,
        partialResponse: String,
        terminalError: String?,
        updatedAt: Long
    ): Int {
        var updated = 0
        runs.update { rows ->
            rows.map { row ->
                if (row.localRunId == localRunId && row.phase !in setOf("COMPLETED", "FAILED", "STOPPED")) {
                    updated++
                    row.copy(
                        runId = runId ?: row.runId,
                        phase = phase,
                        currentActivity = currentActivity,
                        activityStepsJson = activityStepsJson,
                        partialResponse = partialResponse,
                        terminalError = terminalError,
                        updatedAt = updatedAt
                    )
                } else row
            }
        }
        return updated
    }

    override suspend fun updateAgentRunPhase(
        localRunId: String,
        phase: String,
        currentActivity: String,
        updatedAt: Long
    ): Int {
        var updated = 0
        runs.update { rows ->
            rows.map { row ->
                if (row.localRunId == localRunId && row.phase !in setOf("COMPLETED", "FAILED", "STOPPED")) {
                    updated++
                    row.copy(
                        phase = phase,
                        currentActivity = currentActivity,
                        terminalError = null,
                        updatedAt = updatedAt
                    )
                } else row
            }
        }
        return updated
    }

    override suspend fun markAgentRunTerminal(
        localRunId: String,
        phase: String,
        partialResponse: String,
        terminalError: String?,
        timestamp: Long
    ): Int {
        var updated = 0
        runs.update { rows ->
            rows.map { row ->
                if (row.localRunId == localRunId && row.phase !in setOf("COMPLETED", "FAILED", "STOPPED")) {
                    updated++
                    row.copy(
                        phase = phase,
                        partialResponse = partialResponse,
                        terminalError = terminalError,
                        updatedAt = timestamp,
                        completedAt = timestamp
                    )
                } else row
            }
        }
        return updated
    }

    override suspend fun getMessageById(messageId: Int, gatewayConfigId: String): ChatMessageEntity? =
        messages.value.firstOrNull { it.id == messageId && it.gatewayConfigId == gatewayConfigId }

    override suspend fun getMessageByClientRequestId(
        gatewayConfigId: String,
        clientRequestId: String
    ): ChatMessageEntity? = messages.value.firstOrNull {
        it.gatewayConfigId == gatewayConfigId && it.clientRequestId == clientRequestId
    }

    override suspend fun getMessageByRemoteId(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        remoteMessageId: String
    ): ChatMessageEntity? = messages.value.firstOrNull {
        it.gatewayConfigId == gatewayConfigId && it.agentId == agentId &&
            it.sessionId == sessionId && it.remoteMessageId == remoteMessageId
    }

    override suspend fun findUnlinkedMatchingMessage(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        senderType: String,
        textContent: String
    ): ChatMessageEntity? = messages.value
        .filter {
            it.gatewayConfigId == gatewayConfigId && it.agentId == agentId &&
                it.sessionId == sessionId && it.senderType == senderType &&
                it.textContent == textContent && it.remoteMessageId == null
        }
        .minWithOrNull(compareBy<ChatMessageEntity> { it.timestamp }.thenBy { it.id })

    override suspend fun linkRemoteMessageId(messageId: Int, remoteMessageId: String): Int {
        var updated = 0
        messages.update { rows ->
            rows.map { row ->
                if (row.id == messageId && row.remoteMessageId == null) {
                    updated++
                    row.copy(remoteMessageId = remoteMessageId)
                } else row
            }
        }
        return updated
    }

    override suspend fun deleteMessage(messageId: Int, gatewayConfigId: String) {
        messages.update { current ->
            current.filterNot { it.id == messageId && it.gatewayConfigId == gatewayConfigId }
        }
    }

    override suspend fun getRetryableUserMessages(gatewayConfigId: String): List<ChatMessageEntity> = messages.value
        .filter {
            it.gatewayConfigId == gatewayConfigId &&
                it.senderType == "USER" &&
                it.deliveryStatus in setOf("failed", "queued")
        }
        .sortedBy { it.timestamp }

    override suspend fun getPendingUserMessages(gatewayConfigId: String): List<ChatMessageEntity> = messages.value
        .filter {
            it.gatewayConfigId == gatewayConfigId &&
                it.senderType == "USER" &&
                it.deliveryStatus in setOf("sending", "failed", "queued")
        }
        .sortedBy { it.timestamp }

    override suspend fun updateMessageDeliveryStatus(
        messageId: Int,
        gatewayConfigId: String,
        status: String,
        timestamp: Long,
        retryIncrement: Int
    ): Int {
        var updated = 0
        messages.update { current ->
            current.map { message ->
                if (message.id == messageId && message.gatewayConfigId == gatewayConfigId) {
                    updated++
                    message.copy(
                        deliveryStatus = status,
                        retryCount = message.retryCount + retryIncrement,
                        deliveryUpdatedAt = timestamp
                    )
                } else {
                    message
                }
            }
        }
        return updated
    }

    override suspend fun claimMessageForRetry(
        messageId: Int,
        gatewayConfigId: String,
        timestamp: Long,
        staleBefore: Long
    ): Int {
        val message = getMessageById(messageId, gatewayConfigId) ?: return 0
        val retryable = message.deliveryStatus in setOf("failed", "queued") ||
            (message.deliveryStatus == "sending" && message.deliveryUpdatedAt <= staleBefore)
        if (message.senderType != "USER" || !retryable) return 0
        return updateMessageDeliveryStatus(messageId, gatewayConfigId, "sending", timestamp)
    }

    override suspend fun requeueMessageAfterFailure(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        timestamp: Long
    ): Int {
        if (!isMessageClaimActive(messageId, gatewayConfigId, claimedAt)) return 0
        return updateMessageDeliveryStatus(
            messageId,
            gatewayConfigId,
            "queued",
            timestamp,
            retryIncrement = 1
        )
    }

    override suspend fun releaseRetryClaim(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        timestamp: Long
    ): Int {
        if (!isMessageClaimActive(messageId, gatewayConfigId, claimedAt)) return 0
        return updateMessageDeliveryStatus(messageId, gatewayConfigId, "queued", timestamp)
    }

    override suspend fun getPendingMessageIdsForSession(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String
    ): List<Int> = messages.value.filter {
        it.gatewayConfigId == gatewayConfigId &&
            it.agentId == agentId &&
            it.sessionId == sessionId &&
            it.senderType == "USER" &&
            it.deliveryStatus in setOf("sending", "queued", "failed")
    }.map { it.id }

    override suspend fun getPendingMessageIdsForAgent(
        gatewayConfigId: String,
        agentId: String
    ): List<Int> = messages.value.filter {
        it.gatewayConfigId == gatewayConfigId &&
            it.agentId == agentId &&
            it.senderType == "USER" &&
            it.deliveryStatus in setOf("sending", "queued", "failed")
    }.map { it.id }

    override suspend fun markMessageGatewayChanged(messageId: Int, gatewayConfigId: String): Int {
        val message = getMessageById(messageId, gatewayConfigId) ?: return 0
        if (message.senderType != "USER" || message.deliveryStatus !in setOf("sending", "queued", "failed")) return 0
        return updateMessageDeliveryStatus(messageId, gatewayConfigId, "gateway_changed", message.timestamp)
    }

    override suspend fun markClaimGatewayChanged(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        timestamp: Long
    ): Int {
        if (!isMessageClaimActive(messageId, gatewayConfigId, claimedAt)) return 0
        return updateMessageDeliveryStatus(messageId, gatewayConfigId, "gateway_changed", timestamp)
    }

    override suspend fun isMessageSending(messageId: Int, gatewayConfigId: String): Boolean =
        getMessageById(messageId, gatewayConfigId)?.deliveryStatus == "sending"

    override suspend fun isMessageClaimActive(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long
    ): Boolean = getMessageById(messageId, gatewayConfigId)?.let {
        it.deliveryStatus in setOf("sending", "accepted") && it.deliveryUpdatedAt == claimedAt
    } == true

    override suspend fun renewMessageClaim(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        renewedAt: Long
    ): Int {
        if (!isMessageClaimActive(messageId, gatewayConfigId, claimedAt)) return 0
        val status = getMessageById(messageId, gatewayConfigId)?.deliveryStatus ?: return 0
        return updateMessageDeliveryStatus(messageId, gatewayConfigId, status, renewedAt)
    }

    override suspend fun markMessageSent(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        timestamp: Long
    ): Int {
        if (!isMessageClaimActive(messageId, gatewayConfigId, claimedAt)) return 0
        return updateMessageDeliveryStatus(messageId, gatewayConfigId, "sent", timestamp)
    }

    override suspend fun markMessageAccepted(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        acceptedAt: Long
    ): Int {
        val message = getMessageById(messageId, gatewayConfigId) ?: return 0
        if (message.deliveryStatus != "sending" || message.deliveryUpdatedAt != claimedAt) return 0
        return updateMessageDeliveryStatus(messageId, gatewayConfigId, "accepted", acceptedAt)
    }

    override suspend fun blockPendingMessagesForGatewayChange(gatewayConfigId: String) {
        messages.update { current ->
            current.map { message ->
                if (
                    message.gatewayConfigId == gatewayConfigId &&
                    message.senderType == "USER" &&
                    message.deliveryStatus in setOf("sending", "queued", "failed")
                ) {
                    message.copy(deliveryStatus = "gateway_changed")
                } else {
                    message
                }
            }
        }
    }

    override suspend fun releaseAllSendingClaims(gatewayConfigId: String, timestamp: Long): Int {
        var updated = 0
        messages.update { current ->
            current.map { message ->
                if (
                    message.gatewayConfigId == gatewayConfigId &&
                    message.senderType == "USER" &&
                    message.deliveryStatus == "sending"
                ) {
                    updated++
                    message.copy(deliveryStatus = "queued", deliveryUpdatedAt = timestamp)
                } else {
                    message
                }
            }
        }
        return updated
    }

    override suspend fun insertThought(thought: ThoughtEntity) {
        thoughts.update { it + thought }
    }

    override suspend fun upsertSession(session: AgentSessionEntity) {
        sessions.update { current ->
            (current.filterNot {
                it.gatewayConfigId == session.gatewayConfigId &&
                    it.agentId == session.agentId &&
                    it.sessionId == session.sessionId
            } + session)
                .sortedWith(sessionComparator)
        }
    }

    override suspend fun updateSessionSummary(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        summary: String,
        lastActivityAt: Long
    ) {
        sessions.update { current ->
            current.map { session ->
                if (session.gatewayConfigId == gatewayConfigId && session.agentId == agentId && session.sessionId == sessionId) {
                    session.copy(summary = summary, lastActivityAt = lastActivityAt)
                } else {
                    session
                }
            }.sortedWith(sessionComparator)
        }
    }

    override suspend fun markSessionRemoteSynced(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        remoteSyncedAt: Long,
        messageCount: Int
    ) {
        sessions.update { rows ->
            rows.map { row ->
                if (row.gatewayConfigId == gatewayConfigId && row.agentId == agentId && row.sessionId == sessionId) {
                    row.copy(remoteSyncedAt = remoteSyncedAt, messageCount = maxOf(row.messageCount, messageCount))
                } else row
            }
        }
    }

    override suspend fun clearMessagesForSession(gatewayConfigId: String, agentId: String, sessionId: String) {
        messages.update { current ->
            current.filterNot { it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId }
        }
    }

    override suspend fun clearThoughtsForSession(gatewayConfigId: String, agentId: String, sessionId: String) {
        thoughts.update { current ->
            current.filterNot { it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId }
        }
    }

    override suspend fun deleteSession(gatewayConfigId: String, agentId: String, sessionId: String) {
        sessions.update { current ->
            current.filterNot { it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId }
                .sortedWith(sessionComparator)
        }
    }

    override suspend fun renameSession(gatewayConfigId: String, agentId: String, sessionId: String, title: String) {
        sessions.update { current ->
            current.map { session ->
                if (session.gatewayConfigId == gatewayConfigId && session.agentId == agentId && session.sessionId == sessionId) {
                    session.copy(title = title)
                } else {
                    session
                }
            }.sortedWith(sessionComparator)
        }
    }

    override suspend fun setSessionPinned(gatewayConfigId: String, agentId: String, sessionId: String, pinned: Boolean) {
        sessions.update { current ->
            current.map { session ->
                if (session.gatewayConfigId == gatewayConfigId && session.agentId == agentId && session.sessionId == sessionId) {
                    session.copy(pinned = pinned)
                } else {
                    session
                }
            }.sortedWith(sessionComparator)
        }
    }

    override suspend fun setSessionArchived(gatewayConfigId: String, agentId: String, sessionId: String, archived: Boolean) {
        sessions.update { current ->
            current.map { session ->
                if (session.gatewayConfigId == gatewayConfigId && session.agentId == agentId && session.sessionId == sessionId) {
                    session.copy(archived = archived)
                } else {
                    session
                }
            }.sortedWith(sessionComparator)
        }
    }

    override suspend fun clearMessages(gatewayConfigId: String) {
        messages.update { rows -> rows.filterNot { it.gatewayConfigId == gatewayConfigId } }
    }

    override suspend fun clearThoughts(gatewayConfigId: String) {
        thoughts.update { rows -> rows.filterNot { it.gatewayConfigId == gatewayConfigId } }
    }

    override suspend fun getDevMockAgentIds(gatewayConfigId: String): List<String> = agents.value
        .filter { agent ->
            agent.gatewayConfigId == gatewayConfigId && (
                agent.endpoint.contains("/api/mock-agents/") ||
                    agent.endpoint.startsWith("http://10.0.2.2:") ||
                    agent.endpoint.startsWith("http://localhost:") ||
                    agent.endpoint.startsWith("http://127.0.0.1:")
                )
        }
        .map { it.agentId }

    override suspend fun deleteMessagesForAgents(gatewayConfigId: String, agentIds: List<String>) {
        messages.update { current ->
            current.filterNot { it.gatewayConfigId == gatewayConfigId && it.agentId in agentIds }
        }
    }

    override suspend fun deleteThoughtsForAgents(gatewayConfigId: String, agentIds: List<String>) {
        thoughts.update { current ->
            current.filterNot { it.gatewayConfigId == gatewayConfigId && it.agentId in agentIds }
        }
    }

    override suspend fun deleteSessionsForAgents(gatewayConfigId: String, agentIds: List<String>) {
        sessions.update { current ->
            current.filterNot { it.gatewayConfigId == gatewayConfigId && it.agentId in agentIds }
        }
    }

    override suspend fun deleteAgentsByIds(gatewayConfigId: String, agentIds: List<String>) {
        agents.update { current ->
            current.filterNot { it.gatewayConfigId == gatewayConfigId && it.agentId in agentIds }
        }
    }

    override suspend fun adoptLegacyMessages(gatewayConfigId: String) {
        messages.update { rows ->
            rows.map { if (it.gatewayConfigId == LEGACY_GATEWAY_CONFIG_ID) it.copy(gatewayConfigId = gatewayConfigId) else it }
        }
    }

    override suspend fun adoptLegacyThoughts(gatewayConfigId: String) {
        thoughts.update { rows ->
            rows.map { if (it.gatewayConfigId == LEGACY_GATEWAY_CONFIG_ID) it.copy(gatewayConfigId = gatewayConfigId) else it }
        }
    }

    override suspend fun adoptLegacySessions(gatewayConfigId: String) {
        sessions.update { rows ->
            rows.map { if (it.gatewayConfigId == LEGACY_GATEWAY_CONFIG_ID) it.copy(gatewayConfigId = gatewayConfigId) else it }
        }
    }

    override suspend fun adoptLegacyAgents(gatewayConfigId: String) {
        agents.update { rows ->
            rows.map { if (it.gatewayConfigId == LEGACY_GATEWAY_CONFIG_ID) it.copy(gatewayConfigId = gatewayConfigId) else it }
        }
    }

    override suspend fun adoptLegacyAgentRuns(gatewayConfigId: String) {
        runs.update { rows ->
            rows.map { if (it.gatewayConfigId == LEGACY_GATEWAY_CONFIG_ID) it.copy(gatewayConfigId = gatewayConfigId) else it }
        }
    }

    override suspend fun countLegacyGatewayRows(): Int =
        messages.value.count { it.gatewayConfigId == LEGACY_GATEWAY_CONFIG_ID } +
            thoughts.value.count { it.gatewayConfigId == LEGACY_GATEWAY_CONFIG_ID } +
            sessions.value.count { it.gatewayConfigId == LEGACY_GATEWAY_CONFIG_ID } +
            agents.value.count { it.gatewayConfigId == LEGACY_GATEWAY_CONFIG_ID } +
            runs.value.count { it.gatewayConfigId == LEGACY_GATEWAY_CONFIG_ID }

    override suspend fun countGatewayRows(gatewayConfigId: String): Int =
        messages.value.count { it.gatewayConfigId == gatewayConfigId } +
            thoughts.value.count { it.gatewayConfigId == gatewayConfigId } +
            sessions.value.count { it.gatewayConfigId == gatewayConfigId } +
            agents.value.count { it.gatewayConfigId == gatewayConfigId } +
            runs.value.count { it.gatewayConfigId == gatewayConfigId }

    override suspend fun rekeyMessages(oldId: String, newId: String) {
        messages.update { rows ->
            rows.map { if (it.gatewayConfigId == oldId) it.copy(gatewayConfigId = newId) else it }
        }
    }

    override suspend fun rekeyThoughts(oldId: String, newId: String) {
        thoughts.update { rows ->
            rows.map { if (it.gatewayConfigId == oldId) it.copy(gatewayConfigId = newId) else it }
        }
    }

    override suspend fun rekeySessions(oldId: String, newId: String) {
        sessions.update { rows ->
            rows.map { if (it.gatewayConfigId == oldId) it.copy(gatewayConfigId = newId) else it }
        }
    }

    override suspend fun rekeyAgents(oldId: String, newId: String) {
        agents.update { rows ->
            rows.map { if (it.gatewayConfigId == oldId) it.copy(gatewayConfigId = newId) else it }
        }
    }

    override suspend fun rekeyAgentRuns(oldId: String, newId: String) {
        runs.update { rows ->
            rows.map { if (it.gatewayConfigId == oldId) it.copy(gatewayConfigId = newId) else it }
        }
    }

    override suspend fun deleteDevMockAgents(gatewayConfigId: String) {
        val agentIds = getDevMockAgentIds(gatewayConfigId)
        if (agentIds.isEmpty()) return
        deleteMessagesForAgents(gatewayConfigId, agentIds)
        deleteThoughtsForAgents(gatewayConfigId, agentIds)
        deleteSessionsForAgents(gatewayConfigId, agentIds)
        deleteAgentsByIds(gatewayConfigId, agentIds)
    }

    fun agentIds(): List<String> = agents.value.map { it.agentId }.sorted()

    fun sessionAgentIds(): List<String> = sessions.value.map { it.agentId }.distinct().sorted()

    fun messageAgentIds(): List<String> = messages.value.map { it.agentId }.distinct().sorted()

    fun thoughtAgentIds(): List<String> = thoughts.value.map { it.agentId }.distinct().sorted()

    fun messageSessionIds(): List<String> = messages.value.map { it.sessionId }.distinct().sorted()

    fun thoughtSessionIds(): List<String> = thoughts.value.map { it.sessionId }.distinct().sorted()

    fun messagesSnapshot(): List<ChatMessageEntity> = messages.value

    fun thoughtsSnapshot(): List<ThoughtEntity> = thoughts.value

    fun runsSnapshot(): List<AgentRunEntity> = runs.value

    override suspend fun updateUndeliveredMessageText(
        messageId: Int,
        gatewayConfigId: String,
        text: String,
        newClientRequestId: String,
        now: Long
    ): Int {
        var updated = 0
        messages.update { current ->
            current.map {
                if (
                    it.id == messageId && it.gatewayConfigId == gatewayConfigId && it.senderType == "USER" &&
                    it.deliveryStatus in setOf("failed", "queued")
                ) {
                    updated++
                    it.copy(textContent = text, clientRequestId = newClientRequestId, deliveryUpdatedAt = now)
                } else {
                    it
                }
            }
        }
        return updated
    }

    override suspend fun deleteMessagesFrom(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        fromTs: Long,
        fromId: Int
    ): Int {
        val doomed = messages.value.filter {
            it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId &&
                (it.timestamp > fromTs || (it.timestamp == fromTs && it.id >= fromId))
        }.map { it.id }.toSet()
        messages.update { current -> current.filterNot { it.gatewayConfigId == gatewayConfigId && it.id in doomed } }
        runs.update { current -> current.filterNot { it.gatewayConfigId == gatewayConfigId && it.messageId in doomed } }
        return doomed.size
    }

    override suspend fun deleteThoughtsFrom(gatewayConfigId: String, agentId: String, sessionId: String, fromTs: Long): Int {
        val before = thoughts.value.size
        thoughts.update { current ->
            current.filterNot {
                it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId &&
                    it.timestamp >= fromTs
            }
        }
        return before - thoughts.value.size
    }

    override suspend fun deleteAgentRunsFrom(gatewayConfigId: String, agentId: String, sessionId: String, fromTs: Long): Int {
        val before = runs.value.size
        runs.update { current ->
            current.filterNot {
                it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId &&
                    it.startedAt >= fromTs
            }
        }
        return before - runs.value.size
    }

    override suspend fun getLinkedRemoteIds(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String
    ): List<com.universal.messenger.db.LinkedRemoteId> = messages.value
        .filter {
            it.gatewayConfigId == gatewayConfigId && it.agentId == agentId && it.sessionId == sessionId &&
                it.remoteMessageId != null
        }
        .map { com.universal.messenger.db.LinkedRemoteId(it.id, requireNotNull(it.remoteMessageId)) }

    override suspend fun deleteMessagesByIds(gatewayConfigId: String, ids: List<Int>): Int {
        val before = messages.value.size
        messages.update { current -> current.filterNot { it.gatewayConfigId == gatewayConfigId && it.id in ids } }
        return before - messages.value.size
    }

    companion object {
        private val sessionComparator =
            compareByDescending<AgentSessionEntity> { it.lastActivityAt }
                .thenByDescending { it.createdAt }
    }
}

internal class GatedAssistantInsertChatDao(
    initialAgents: List<AgentEntity>,
    initialSessions: List<AgentSessionEntity>
) : FakeChatDao(
    initialAgents = initialAgents,
    initialSessions = initialSessions
) {
    val assistantInsertStarted = CompletableDeferred<Unit>()
    val allowAssistantInsert = CompletableDeferred<Unit>()

    override suspend fun insertMessage(message: ChatMessageEntity): Long {
        if (message.senderType == "AGENT") {
            assistantInsertStarted.complete(Unit)
            allowAssistantInsert.await()
        }
        return super.insertMessage(message)
    }
}

internal class CommitThenSuspendUserInsertChatDao(
    initialAgents: List<AgentEntity>,
    initialSessions: List<AgentSessionEntity>
) : FakeChatDao(
    initialAgents = initialAgents,
    initialSessions = initialSessions
) {
    val userInsertCommitted = CompletableDeferred<Unit>()

    override suspend fun insertMessage(message: ChatMessageEntity): Long {
        val id = super.insertMessage(message)
        if (message.senderType == "USER") {
            userInsertCommitted.complete(Unit)
            kotlinx.coroutines.awaitCancellation()
        }
        return id
    }
}

private fun AgentEntity(
    agentId: String,
    name: String,
    avatarUrl: String,
    description: String,
    endpoint: String,
    agentType: String = "hermes",
    status: String = "connected",
    capabilities: String = "",
    runtimeCapabilitiesJson: String = "",
    validatedAt: Long = 0L
): AgentEntity = com.universal.messenger.db.AgentEntity(
    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
    agentId = agentId,
    name = name,
    avatarUrl = avatarUrl,
    description = description,
    endpoint = endpoint,
    agentType = agentType,
    status = status,
    capabilities = capabilities,
    runtimeCapabilitiesJson = runtimeCapabilitiesJson,
    validatedAt = validatedAt
)

private fun AgentSessionEntity(
    agentId: String,
    sessionId: String,
    title: String,
    summary: String = "",
    status: String = "active",
    createdAt: Long = 0L,
    lastActivityAt: Long = 0L,
    pinned: Boolean = false,
    archived: Boolean = false
): AgentSessionEntity = com.universal.messenger.db.AgentSessionEntity(
    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
    agentId = agentId,
    sessionId = sessionId,
    title = title,
    summary = summary,
    status = status,
    createdAt = createdAt,
    lastActivityAt = lastActivityAt,
    pinned = pinned,
    archived = archived
)

private fun ChatMessageEntity(
    id: Int = 0,
    agentId: String = "hermes",
    sessionId: String = "default",
    senderType: String,
    textContent: String?,
    cardId: String?,
    cardSchema: String?,
    timestamp: Long,
    deliveryStatus: String = "sent",
    retryCount: Int = 0,
    clientRequestId: String = "",
    deliveryUpdatedAt: Long = timestamp,
    remoteMessageId: String? = null
): ChatMessageEntity = com.universal.messenger.db.ChatMessageEntity(
    id = id,
    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
    agentId = agentId,
    sessionId = sessionId,
    senderType = senderType,
    textContent = textContent,
    cardId = cardId,
    cardSchema = cardSchema,
    timestamp = timestamp,
    deliveryStatus = deliveryStatus,
    retryCount = retryCount,
    clientRequestId = clientRequestId,
    deliveryUpdatedAt = deliveryUpdatedAt,
    remoteMessageId = remoteMessageId
)

private fun ThoughtEntity(
    id: Int = 0,
    agentId: String = "hermes",
    sessionId: String = "default",
    state: String,
    activity: String,
    thought: String?,
    connector: String?,
    timestamp: Long
): ThoughtEntity = com.universal.messenger.db.ThoughtEntity(
    id = id,
    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
    agentId = agentId,
    sessionId = sessionId,
    state = state,
    activity = activity,
    thought = thought,
    connector = connector,
    timestamp = timestamp
)
