package com.universal.messenger.viewmodel

import androidx.lifecycle.viewModelScope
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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SetupAttemptOrderingTest {
    /**
     * Unconfined Main makes viewModelScope work run eagerly so setup ordering tests do not
     * depend on wall-clock polling races or advanceUntilIdle against long-lived collectors
     * (message observation, onGatewayChanged awaitCancellation, health/discover probes).
     */
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule(UnconfinedTestDispatcher())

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
        val viewModel = mainDispatcherRule.track(ChatViewModel(
            streamProcessor = StreamProcessor(
                client = gatewayClient,
                json = json,
                setupClient = setupClient
            ),
            gatewayAuthProvider = GatewayAuthProvider()
        ))
        try {
            viewModel.handleIntent(
                ChatIntent.ApplyConnectionLink("https://slow.example/setup?code=first12")
            )
            firstRequestStarted.await()
            viewModel.handleIntent(
                ChatIntent.ApplyConnectionLink("https://new.example/setup?code=second12")
            )
            waitForCondition {
                viewModel.uiState.value.gatewayBaseUrl == "https://new.example" &&
                    viewModel.uiState.value.gatewayApiKey == "new-key"
            }
            releaseFirstResponse.complete(Unit)
            // Wall-clock settle: older MockEngine work may resume off the test scheduler.
            // Assert continuously so a late override fails the test rather than racing past a single check.
            val settleUntil = System.currentTimeMillis() + 50L
            while (System.currentTimeMillis() < settleUntil) {
                assertEquals("https://new.example", viewModel.uiState.value.gatewayBaseUrl)
                assertEquals("new-key", viewModel.uiState.value.gatewayApiKey)
                Thread.sleep(5)
            }
        } finally {
            disposeTestViewModel(viewModel, setupClient, gatewayClient)
        }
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
        val viewModel = mainDispatcherRule.track(ChatViewModel(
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
        ))
        try {
            viewModel.handleIntent(
                ChatIntent.ApplyConnectionLink("https://first.example/setup?code=first12")
            )
            transitionStarted.await()
            viewModel.handleIntent(
                ChatIntent.ApplyConnectionLink("https://second.example/setup?code=second12")
            )
            waitForCondition(details = { "error=${viewModel.uiState.value.error} scheduled=$scheduled" }) {
                viewModel.uiState.value.error?.startsWith("Setup code failed") == true &&
                    21 in scheduled
            }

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
            waitForCondition(details = {
                "messages=${viewModel.uiState.value.messages.map { it::class.simpleName to (it as? ChatMessage.AgentText)?.text }}"
            }) {
                viewModel.uiState.value.messages.any {
                    it is ChatMessage.AgentText && it.text == "collector restored"
                }
            }
        } finally {
            disposeTestViewModel(viewModel, setupClient, gatewayClient)
        }
    }

    /**
     * Cancel viewModelScope and close clients so background health/discover work cannot resume
     * onto Main after the rule resets Dispatchers.Main between tests.
     */
    private fun disposeTestViewModel(
        viewModel: ChatViewModel,
        setupClient: HttpClient,
        gatewayClient: HttpClient
    ) {
        viewModel.viewModelScope.cancel()
        setupClient.close()
        gatewayClient.close()
        // Brief settle so in-flight DefaultDispatcher resumes observe cancellation first.
        Thread.sleep(25)
    }

    /**
     * Poll with real wall-clock sleeps. Setup redemption and MockEngine resume on non-test
     * dispatchers; runTest virtual delay would busy-spin without waiting for those completions.
     */
    private fun waitForCondition(
        timeoutMillis: Long = 5_000L,
        details: () -> String = { "" },
        predicate: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!predicate()) {
            if (System.currentTimeMillis() >= deadline) {
                throw AssertionError("Timed out waiting for condition. ${details()}")
            }
            Thread.sleep(10)
        }
    }
}
