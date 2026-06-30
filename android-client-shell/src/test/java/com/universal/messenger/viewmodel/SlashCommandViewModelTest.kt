package com.universal.messenger.viewmodel

import com.universal.messenger.model.HermesCommandChips
import com.universal.messenger.network.StreamProcessor
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SlashCommandViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun helpCommandFallsBackToLocalCatalogWhenGatewayFails() = runTest {
        val viewModel = ChatViewModel(
            streamProcessor = StreamProcessor(
                client = HttpClient(
                    MockEngine {
                        respondError(HttpStatusCode.ServiceUnavailable)
                    }
                ) {
                    install(ContentNegotiation) {
                        json(Json { ignoreUnknownKeys = true })
                    }
                },
                json = Json { ignoreUnknownKeys = true },
                useMockStream = true
            ),
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider()
        )

        viewModel.handleIntent(
            ChatIntent.ExecuteSlashCommand(
                rawText = "/h",
                command = HermesCommandChips.first { it.slashName == "help" }
            )
        )
        waitForCondition {
            viewModel.uiState.value.messages.any {
                it is ChatMessage.AgentText && it.text.contains("commands:")
            }
        }

        val state = viewModel.uiState.value
        assertEquals(null, state.error)
        assertTrue(state.messages.any { it == ChatMessage.Command("/help") })
        assertTrue(state.messages.any { it is ChatMessage.AgentText && it.text.contains("/summarize") })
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
