package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.db.ChatMessageEntity
import com.universal.messenger.network.GatewayAuthProvider
import com.universal.messenger.network.StreamProcessor
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SetupAttemptOrderingTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun slowerOlderSetupLinkCannotOverrideTheLatestExplicitChoice() = runTest {
        val json = Json { ignoreUnknownKeys = true }
        val firstRequestStarted = CompletableDeferred<Unit>()
        val releaseFirstResponse = CompletableDeferred<Unit>()
        val setupClient = HttpClient(
            MockEngine { request ->
                when (request.url.host) {
                    "slow.example" -> {
                        firstRequestStarted.complete(Unit)
                        releaseFirstResponse.await()
                        respond(
                            content = """{"gatewayUrl":"https://slow.example","gatewayApiKey":"old-key"}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json")
                        )
                    }
                    else -> respond(
                        content = """{"gatewayUrl":"https://new.example","gatewayApiKey":"new-key"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json")
                    )
                }
            }
        ) {
            install(ContentNegotiation) { json(json) }
        }
        val gatewayClient = HttpClient(
            MockEngine {
                respond(
                    content = """{"gatewayUrl":"https://new.example","agents":[]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            }
        ) {
            install(ContentNegotiation) { json(json) }
        }
        val viewModel = ChatViewModel(
            streamProcessor = StreamProcessor(
                client = gatewayClient,
                json = json,
                setupClient = setupClient
            ),
            gatewayAuthProvider = GatewayAuthProvider()
        )

        viewModel.handleIntent(
            ChatIntent.ApplyConnectionLink("https://slow.example/setup?code=first12")
        )
        firstRequestStarted.await()
        viewModel.handleIntent(
            ChatIntent.ApplyConnectionLink("https://new.example/setup?code=second12")
        )
        advanceUntilIdle()
        assertEquals("https://new.example", viewModel.uiState.value.gatewayBaseUrl)
        assertEquals("new-key", viewModel.uiState.value.gatewayApiKey)

        releaseFirstResponse.complete(Unit)
        advanceUntilIdle()

        assertEquals("https://new.example", viewModel.uiState.value.gatewayBaseUrl)
        assertEquals("new-key", viewModel.uiState.value.gatewayApiKey)
    }

    @Test
    fun failedNewerSetupRestoresThePreviousCollectorsAndRetryWork() = runTest {
        val json = Json { ignoreUnknownKeys = true }
        val transitionStarted = CompletableDeferred<Unit>()
        val scheduled = mutableListOf<Int>()
        val setupClient = HttpClient(
            MockEngine { request ->
                if (request.url.host == "first.example") {
                    respond(
                        content = """{"gatewayUrl":"https://first.example","gatewayApiKey":"first-key"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json")
                    )
                } else {
                    respond(
                        content = """{"error":"setup unavailable"}""",
                        status = HttpStatusCode.BadGateway,
                        headers = headersOf(HttpHeaders.ContentType, "application/json")
                    )
                }
            }
        ) {
            install(ContentNegotiation) { json(json) }
        }
        val gatewayClient = HttpClient(
            MockEngine {
                respond(
                    content = """{"gatewayUrl":"http://10.0.2.2:3000","agents":[]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            }
        ) {
            install(ContentNegotiation) { json(json) }
        }
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Agent",
                    endpoint = "http://localhost/hermes"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                    agentId = "hermes",
                    sessionId = "default",
                    title = "Hermes"
                )
            ),
            initialMessages = listOf(
                ChatMessageEntity(
                    id = 21,
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                    agentId = "hermes",
                    sessionId = "default",
                    senderType = "USER",
                    textContent = "queued before setup",
                    cardId = null,
                    cardSchema = null,
                    timestamp = 1L,
                    deliveryStatus = "queued"
                )
            )
        )
        val viewModel = ChatViewModel(
            streamProcessor = StreamProcessor(
                client = gatewayClient,
                json = json,
                setupClient = setupClient
            ),
            gatewayAuthProvider = GatewayAuthProvider(),
            chatDao = dao,
            retryScheduler = { messageId, _, _ -> scheduled += messageId },
            onGatewayChanged = {
                transitionStarted.complete(Unit)
                kotlinx.coroutines.awaitCancellation()
            }
        )

        viewModel.handleIntent(
            ChatIntent.ApplyConnectionLink("https://first.example/setup?code=first12")
        )
        transitionStarted.await()
        viewModel.handleIntent(
            ChatIntent.ApplyConnectionLink("https://second.example/setup?code=second12")
        )
        // Drain setup cancel cleanup, failed redemption, retry reschedule, and discover refresh.
        advanceUntilIdle()

        assertTrue(
            "Expected setup failure to remain visible after concurrent gateway restore/discover",
            viewModel.uiState.value.error?.startsWith("Setup code failed") == true
        )
        assertTrue("Expected queued message retry work to be restored", 21 in scheduled)
        assertEquals("http://10.0.2.2:3000", viewModel.uiState.value.gatewayBaseUrl)

        dao.insertMessage(
            ChatMessageEntity(
                gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                agentId = "hermes",
                sessionId = "default",
                senderType = "AGENT",
                textContent = "collector restored",
                cardId = null,
                cardSchema = null,
                timestamp = 2L
            )
        )
        advanceUntilIdle()

        assertTrue(
            "Expected message collectors to be restored after superseded setup cancel",
            viewModel.uiState.value.messages.any {
                it is ChatMessage.AgentText && it.text == "collector restored"
            }
        )
    }
}
