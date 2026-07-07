package com.universal.messenger.viewmodel

import com.universal.messenger.network.StreamProcessor
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatActionUpdatedUiTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun actionResponseUpdatedUiIsAddedToConversation() = runTest {
        val json = Json { ignoreUnknownKeys = true }
        val viewModel = ChatViewModel(
            streamProcessor = StreamProcessor(
                client = HttpClient(
                    MockEngine {
                        respond(
                            content = """{"success":true,"text":"Updated","updatedUi":{"id":"approval-card","type":"status"}}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json")
                        )
                    }
                ) {
                    install(ContentNegotiation) { json(json) }
                },
                json = json
            ),
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider()
        )

        viewModel.handleIntent(ChatIntent.ExecuteUiAction("approve", emptyMap()))

        waitForCondition {
            viewModel.uiState.value.messages.any {
                it is ChatMessage.GenerativeUiCard && it.cardId == "approval-card"
            }
        }

        val state = viewModel.uiState.value
        assertTrue(state.messages.any { it is ChatMessage.AgentText && it.text == "Updated" })
        assertTrue(state.messages.any { it is ChatMessage.GenerativeUiCard && it.cardId == "approval-card" })
    }

    @Test
    fun actionResponseWrappedUpdatedUiUsesCardIdAndSchema() = runTest {
        val json = Json { ignoreUnknownKeys = true }
        val viewModel = ChatViewModel(
            streamProcessor = StreamProcessor(
                client = HttpClient(
                    MockEngine {
                        respond(
                            content = """{"success":true,"text":"Updated","updatedUi":{"cardId":"gateway-card","schema":{"id":"schema-id","type":"status"}}}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json")
                        )
                    }
                ) {
                    install(ContentNegotiation) { json(json) }
                },
                json = json
            ),
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider()
        )

        viewModel.handleIntent(ChatIntent.ExecuteUiAction("approve", emptyMap()))

        waitForCondition {
            viewModel.uiState.value.messages.any {
                it is ChatMessage.GenerativeUiCard && it.cardId == "gateway-card"
            }
        }

        val state = viewModel.uiState.value
        assertTrue(state.messages.any { it is ChatMessage.GenerativeUiCard && it.cardId == "gateway-card" })
        assertTrue(state.activeGenerativeUi?.get("type")?.toString()?.trim('"') == "status")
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
