package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.StreamSource
import com.universal.messenger.prefs.GatewayCooldown
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** T6-F2: a 429 on the chat send starts the composer cooldown and keeps the message queued. */
class ChatCooldownViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun rateLimitedError(): Throwable {
        val client = HttpClient(MockEngine {
            respond(
                content = """{"success":false,"code":"RATE_LIMITED","policy":"chat-stream","retryAfterSeconds":600}""",
                status = HttpStatusCode.TooManyRequests,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("application/json"),
                    HttpHeaders.RetryAfter to listOf("600")
                )
            )
        }) { expectSuccess = true }
        return requireNotNull(runCatching { client.get("http://localhost/api/chat/stream") }.exceptionOrNull())
    }

    /** Pumps the test dispatcher without advancing virtual time (the cooldown ticker would drain). */
    private fun TestScope.pump(times: Int = 20) = repeat(times) { runCurrent() }

    @Test
    fun rateLimitedSendPublishesCooldownRequeuesOnceAndGatesTheNextSend() = runTest {
        val failure = rateLimitedError()
        val dao = FakeChatDao(
            initialAgents = listOf(
                AgentEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID, agentId = "hermes", name = "Hermes",
                    avatarUrl = "", description = "Agent", endpoint = "http://localhost/hermes"
                )
            ),
            initialSessions = listOf(AgentSessionEntity(
                    gatewayConfigId = TEST_GATEWAY_CONFIG_ID, agentId = "hermes", sessionId = "default", title = "Hermes"
                ))
        )
        val scheduled = mutableListOf<Int>()
        val processor = StreamProcessor(
            client = HttpClient(MockEngine { respond("{}", HttpStatusCode.OK) }),
            json = json,
            streamSourceFactory = { _, _, _, _, _ -> StreamSource { flow { throw failure } } }
        )
        val viewModel = mainDispatcherRule.track(ChatViewModel(
            streamProcessor = processor,
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
            chatDao = dao,
            retryScheduler = { messageId, _, _ -> scheduled += messageId }
        ))
        pump()

        viewModel.handleIntent(ChatIntent.SendMessage("hello"))
        pump()

        val cooldown = viewModel.uiState.value.sendCooldown
        assertNotNull("cooldown published, state=${viewModel.uiState.value}", cooldown)
        assertEquals(GatewayCooldown.Reason.RATE_LIMITED, cooldown!!.reason)
        assertEquals(600_000L, cooldown.totalMillis)
        assertTrue(viewModel.sendCooldownRemainingMillis() > 590_000L)
        assertEquals(
            "Too many requests. You can send again in 10:00.",
            viewModel.uiState.value.error
        )
        val message = dao.messagesSnapshot().single { it.senderType == "USER" }
        assertEquals("queued", message.deliveryStatus)
        assertEquals(listOf(message.id), scheduled)

        viewModel.handleIntent(ChatIntent.SendMessage("second try"))
        pump()
        assertTrue(viewModel.uiState.value.error.orEmpty().startsWith("Please wait"))
        assertEquals(1, dao.messagesSnapshot().count { it.senderType == "USER" })
        assertEquals(1, scheduled.size)
    }
}
