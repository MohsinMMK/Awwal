package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.model.AgentFrame
import com.universal.messenger.model.FrameType
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.StreamSource
import com.universal.messenger.network.createGatewayTestClient
import com.universal.messenger.network.createGatewayTestJson
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Opening a conversation must neither stop its own live run nor undo a newer choice. */
class ChatConversationReentryTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val requests = CopyOnWriteArrayList<String>()

    /** A live run keeps a ticker going, so each test must end its stream or `runTest` never goes idle. */
    private val streamEnd = CompletableDeferred<Unit>()

    private fun processor(beforeResponse: suspend (path: String) -> Unit = {}) = StreamProcessor(
        client = createGatewayTestClient { request ->
            val path = request.url.encodedPath
            requests += "${request.method.value} $path"
            beforeResponse(path)
            val id = path.substringAfter("/sessions/", "").substringBefore('/')
            respond(
                when {
                    path.endsWith("/messages") -> """{"messages":[]}"""
                    path.endsWith("/hermes/sessions") -> """{"sessions":[]}"""
                    id.isNotEmpty() -> """{"session":{"sessionId":"$id","title":"$id","source":"hermes"}}"""
                    else ->
                        """{"commands":[],"agents":[{"agentId":"hermes","name":"Hermes",""" +
                            """"endpoint":"http://localhost/hermes","status":"connected",""" +
                            """"runtimeCapabilities":{"streaming":true,"commands":true,"sessions":true}}]}"""
                },
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json")
            )
        },
        json = createGatewayTestJson(),
        streamSourceFactory = { _, _, _, _, _ ->
            StreamSource {
                flow {
                    emit(
                        AgentFrame(
                            type = FrameType.TEXT_FRAME,
                            timestamp = "2026-01-01T00:00:00.000Z",
                            payload = buildJsonObject {
                                put("text", "Working on it")
                                put("runId", "run-1")
                            }
                        )
                    )
                    streamEnd.await()
                }
            }
        }
    )

    private fun session(id: String) = AgentSessionEntity(
        gatewayConfigId = TEST_GATEWAY_CONFIG_ID, agentId = "hermes", sessionId = id, title = id, isRemote = true
    )

    private fun viewModel(processor: StreamProcessor) = mainDispatcherRule.track(
        ChatViewModel(
            streamProcessor = processor,
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
            chatDao = FakeChatDao(
                initialAgents = listOf(
                    AgentEntity(
                        gatewayConfigId = TEST_GATEWAY_CONFIG_ID, agentId = "hermes", name = "Hermes",
                        avatarUrl = "", description = "Agent", endpoint = "http://localhost/hermes",
                        runtimeCapabilitiesJson = """{"streaming":true,"commands":true,"sessions":true}"""
                    )
                ),
                initialSessions = listOf(session("stored-a"), session("stored-b"))
            )
        )
    )

    private fun TestScope.settle(millis: Long = 3_000, predicate: () -> Boolean = { false }): Boolean {
        val deadline = System.currentTimeMillis() + millis
        do {
            runCurrent()
            if (predicate()) return true
            Thread.sleep(5)
        } while (System.currentTimeMillis() < deadline)
        return predicate()
    }

    @Test
    fun reopeningTheRunningConversationKeepsItsRun() = runTest {
        val vm = viewModel(processor())
        try {
            vm.handleIntent(ChatIntent.OpenChat("hermes", "stored-a"))
            assertTrue(settle { vm.uiState.value.activeSessionId == "stored-a" })
            settle(millis = 200)
            vm.handleIntent(ChatIntent.SendMessage("hello"))
            assertTrue("state=${vm.uiState.value}", settle { vm.uiState.value.activeRunId == "run-1" })

            vm.handleIntent(ChatIntent.OpenChat("hermes", "stored-a"))
            vm.handleIntent(ChatIntent.SwitchAgent("hermes"))
            settle(millis = 300)

            assertEquals("run-1", vm.uiState.value.activeRunId)
            assertEquals("Working on it", vm.uiState.value.streamingText)
            assertTrue("requests=$requests", requests.none { "stop" in it || "cancel" in it || "/action" in it })
        } finally {
            streamEnd.complete(Unit)
            vm.handleIntent(ChatIntent.CancelStreaming)
            settle(millis = 300)
        }
    }

    @Test
    fun aSlowRefreshDoesNotReplaceANewerChoice() = runTest {
        val gate = CompletableDeferred<Unit>()
        val vm = viewModel(processor(beforeResponse = { path -> if ("stored-a" in path) gate.await() }))
        settle(millis = 200)

        vm.handleIntent(ChatIntent.OpenChat("hermes", "stored-a"))
        assertTrue(settle { requests.any { "stored-a" in it } })
        vm.handleIntent(ChatIntent.OpenChat("hermes", "stored-b"))
        assertTrue(settle { vm.uiState.value.activeSessionId == "stored-b" })
        gate.complete(Unit)
        settle(millis = 300)

        assertEquals("stored-b", vm.uiState.value.activeSessionId)
    }
}
