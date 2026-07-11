package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputAttachmentType
import com.universal.messenger.network.StreamProcessor
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatAttachmentCapabilityTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun connectedPromptWithUnsupportedAttachmentMarksUserMessageFailed() = runTest {
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                    agentId = "hermes",
                    name = "Hermes",
                    avatarUrl = "",
                    description = "Connected Hermes",
                    endpoint = "https://gateway.example/agents/hermes",
                    agentType = "hermes",
                    status = "connected",
                    capabilities = "chat,commands"
                )
            ),
            initialSessions = listOf(
                AgentSessionEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                    agentId = "hermes",
                    sessionId = "default",
                    title = "Hermes",
                    summary = "",
                    status = "active",
                    createdAt = 1L,
                    lastActivityAt = 1L
                )
            )
        )
        val viewModel = ChatViewModel(
            streamProcessor = StreamProcessor(
                client = HttpClient(MockEngine { respond("{}") }),
                json = Json { ignoreUnknownKeys = true }
            ),
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
            chatDao = dao,
            usesMockStreamFallback = false
        )

        waitForCondition { viewModel.uiState.value.availableAgents.any { it.agentId == "hermes" } }

        viewModel.handleIntent(
            ChatIntent.SendMessage(
                prompt = "summarize receipt",
                attachments = listOf(
                    InputAttachment(
                        id = "local-image",
                        displayName = "receipt.jpg",
                        type = InputAttachmentType.Image,
                        sizeLabel = "12 KB"
                    )
                )
            )
        )

        waitForCondition {
            viewModel.uiState.value.messages.any { it is ChatMessage.User && it.deliveryStatus == "failed" }
        }
        val messages = dao.getMessages(TEST_GATEWAY_CONFIG_ID, "hermes", "default").first()
        assertTrue(messages.any { it.senderType == "USER" && it.textContent == "summarize receipt" && it.deliveryStatus == "failed" })
        assertTrue(messages.any { it.senderType == "AGENT" && it.textContent?.contains("not supported") == true })
    }

    @Test
    fun connectedModeDoesNotInjectMockOcrForAttachments() = runTest {
        val viewModel = ChatViewModel(
            streamProcessor = StreamProcessor(
                client = HttpClient(MockEngine { respond("{}") }),
                json = Json { ignoreUnknownKeys = true }
            ),
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
            usesMockStreamFallback = false
        )

        viewModel.handleIntent(
            ChatIntent.SendMessage(
                prompt = "",
                attachments = listOf(
                    InputAttachment(
                        id = "local-image",
                        displayName = "receipt.jpg",
                        type = InputAttachmentType.Image,
                        sizeLabel = "12 KB"
                    )
                )
            )
        )

        waitForCondition {
            viewModel.uiState.value.messages.any {
                it is ChatMessage.AgentText && it.text.contains("not uploaded")
            }
        }

        val state = viewModel.uiState.value
        assertTrue(state.messages.any { it is ChatMessage.AgentText && it.text.contains("not uploaded") })
        assertFalse(state.messages.any { it is ChatMessage.User && it.text.isBlank() })
        assertFalse(state.messages.any { it is ChatMessage.GenerativeUiCard && it.cardId == "mock_receipt_ocr" })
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
