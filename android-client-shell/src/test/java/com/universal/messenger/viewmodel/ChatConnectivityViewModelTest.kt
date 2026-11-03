package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.model.AgentFrame
import com.universal.messenger.model.ConnectionBannerUi
import com.universal.messenger.model.FrameType
import com.universal.messenger.network.ConnectivityObserver
import com.universal.messenger.network.NetworkStatus
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.StreamSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** T6-F3 ViewModel wiring: connection banner, one re-probe per regain, offline-aware run polling. */
class ChatConnectivityViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeObserver : ConnectivityObserver {
        val flow = MutableStateFlow(NetworkStatus.Unknown.copy(networkHandle = 1L))
        override val status: StateFlow<NetworkStatus> = flow
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val requests = CopyOnWriteArrayList<String>()

    private fun processor(streamSource: StreamSource = StreamSource { flow { } }) = StreamProcessor(
        client = HttpClient(MockEngine { request ->
            requests += request.url.encodedPath
            val body = when {
                request.url.encodedPath.startsWith("/api/chat/runs/") ->
                    """{"runId":"run_1","status":"completed","terminal":true,"output":"Recovered answer"}"""
                request.url.encodedPath.endsWith("/commands") -> """{"agentId":"hermes","commands":[]}"""
                else -> """{"hermes":{"bridgeReady":true},"agents":[{"agentId":"hermes","name":"Hermes","endpoint":"http://localhost/hermes"}]}"""
            }
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }) { install(ContentNegotiation) { json(json) } },
        json = json,
        streamSourceFactory = { _, _, _, _, _ -> streamSource }
    )

    private fun dao() = FakeChatDao(
        initialAgents = listOf(
            AgentEntity(
                gatewayConfigId = TEST_GATEWAY_CONFIG_ID, agentId = "hermes", name = "Hermes",
                avatarUrl = "", description = "Agent", endpoint = "http://localhost/hermes"
            )
        ),
        initialSessions = listOf(
            AgentSessionEntity(gatewayConfigId = TEST_GATEWAY_CONFIG_ID, agentId = "hermes", sessionId = "default", title = "Hermes")
        )
    )

    /** Lets MockEngine (real threads) finish while dispatching the virtual Main queue. */
    private fun TestScope.settle(predicate: () -> Boolean = { false }, millis: Long = 1_000) {
        val deadline = System.currentTimeMillis() + millis
        do {
            runCurrent()
            if (predicate()) return
            Thread.sleep(5)
        } while (System.currentTimeMillis() < deadline)
    }

    private fun discoverCount() = requests.count { it == "/api/setup/discover" }

    @Test
    fun offlineThenOnlineShowsBannerAndReprobesOnce() = runTest {
        val observer = FakeObserver()
        val viewModel = mainDispatcherRule.track(ChatViewModel(
            streamProcessor = processor(),
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
            chatDao = dao(),
            connectivityObserver = observer
        ))
        settle({ viewModel.uiState.value.gatewayConnectionStatus == GatewayConnectionStatus.Online })
        settle(millis = 200)
        val probesBefore = discoverCount()
        assertEquals(ConnectionBannerUi.Hidden, viewModel.uiState.value.connectionBanner)

        observer.flow.value = NetworkStatus.Disconnected
        runCurrent()
        advanceTimeBy(1_600)
        runCurrent()
        assertEquals(ConnectionBannerUi.Offline, viewModel.uiState.value.connectionBanner)

        observer.flow.value = NetworkStatus.Unknown.copy(networkHandle = 2L)
        runCurrent()
        assertEquals(ConnectionBannerUi.Hidden, viewModel.uiState.value.connectionBanner)
        settle({ discoverCount() > probesBefore })
        settle(millis = 200)
        // One gateway refresh = the status probe plus the setup-discover refresh it triggers when
        // online; the regain must cause exactly one such refresh (same count as the initial one).
        assertEquals(probesBefore, discoverCount() - probesBefore)
    }

    @Test
    fun acceptedRunPollingWaitsForTheNetwork() = runTest {
        val observer = FakeObserver()
        val dropAfterAcceptance = StreamSource {
            flow {
                emit(
                    AgentFrame(
                        type = FrameType.TEXT_FRAME,
                        timestamp = "2026-01-01T00:00:00.000Z",
                        payload = buildJsonObject {
                            put("text", "Partial")
                            put("runId", "run_1")
                        }
                    )
                )
                throw java.io.IOException("connection reset")
            }
        }
        val viewModel = mainDispatcherRule.track(ChatViewModel(
            streamProcessor = processor(dropAfterAcceptance),
            gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
            chatDao = dao(),
            connectivityObserver = observer
        ))
        settle(millis = 300)

        observer.flow.value = NetworkStatus.Disconnected
        viewModel.handleIntent(ChatIntent.SendMessage("hello"))
        settle(millis = 200)
        advanceTimeBy(60_000)
        settle(millis = 200)
        assertTrue("no run polling while offline: $requests", requests.none { it.startsWith("/api/chat/runs/") })

        observer.flow.value = NetworkStatus.Unknown.copy(networkHandle = 3L)
        settle({ requests.any { it.startsWith("/api/chat/runs/") } })
        assertTrue("state=${viewModel.uiState.value.streamingState} err=${viewModel.uiState.value.error} req=$requests", requests.any { it == "/api/chat/runs/run_1" })
    }
}
