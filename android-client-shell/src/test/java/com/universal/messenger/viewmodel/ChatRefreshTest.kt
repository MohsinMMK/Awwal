package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.createGatewayTestClient
import com.universal.messenger.network.createGatewayTestJson
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** T5-F2: Home and Agents refresh state, single flight, error copy and isolation from `isLoading`. */
class ChatRefreshTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val requests = CopyOnWriteArrayList<String>()

    private val agentsJson =
        """{"agents":[{"agentId":"hermes","name":"Hermes","endpoint":"http://localhost/hermes","status":"connected"}]}"""

    /** [agents] answers `GET /api/agents`; everything else gets a harmless 200. */
    private fun processor(
        agents: suspend () -> Triple<HttpStatusCode, String, Map<String, String>> =
            { Triple(HttpStatusCode.OK, agentsJson, emptyMap()) }
    ) = StreamProcessor(
        client = createGatewayTestClient { request ->
            val path = request.url.encodedPath
            requests += path
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when {
                path == "/api/agents" -> {
                    val (status, body, extra) = agents()
                    respond(
                        body,
                        status,
                        headersOf(
                            *(listOf(HttpHeaders.ContentType to listOf("application/json")) +
                                extra.map { (k, v) -> k to listOf(v) }).toTypedArray()
                        )
                    )
                }
                path.endsWith("/hermes/sessions") -> respond("""{"sessions":[]}""", HttpStatusCode.OK, json)
                path.endsWith("/commands") -> respond("""{"agentId":"hermes","commands":[]}""", HttpStatusCode.OK, json)
                else -> respond(
                    """{"hermes":{"bridgeReady":true},"agents":[{"agentId":"hermes","name":"Hermes","endpoint":"http://localhost/hermes"}]}""",
                    HttpStatusCode.OK,
                    json
                )
            }
        },
        json = createGatewayTestJson()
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

    private fun viewModel(processor: StreamProcessor) = mainDispatcherRule.track(ChatViewModel(
        streamProcessor = processor,
        gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
        chatDao = dao()
    ))

    /** MockEngine runs on real threads: pump the virtual Main queue until [predicate] holds. */
    private fun TestScope.settle(millis: Long = 2_000, predicate: () -> Boolean = { false }): Boolean {
        val deadline = System.currentTimeMillis() + millis
        do {
            runCurrent()
            if (predicate()) return true
            Thread.sleep(5)
        } while (System.currentTimeMillis() < deadline)
        return predicate()
    }

    private fun agentListCount() = requests.count { it == "/api/agents" }

    @Test
    fun refreshInboxSetsAndClearsRefreshing() = runTest {
        val gate = CompletableDeferred<Unit>()
        val vm = viewModel(processor(agents = { gate.await(); Triple(HttpStatusCode.OK, agentsJson, emptyMap()) }))
        settle(millis = 300)

        vm.handleIntent(ChatIntent.RefreshInbox)
        assertTrue(settle { vm.uiState.value.inboxRefresh.refreshing })
        gate.complete(Unit)
        assertTrue(settle { !vm.uiState.value.inboxRefresh.refreshing })
        val refresh = vm.uiState.value.inboxRefresh
        assertNotNull(refresh.lastSucceededAt)
        assertEquals(null, refresh.error)
        assertEquals(0, refresh.errorSerial)
    }

    @Test
    fun refreshInboxSyncsHermesSessionsWhenHermesPresent() = runTest {
        val vm = viewModel(processor())
        settle(millis = 300)
        val before = requests.count { it == "/api/agents/hermes/sessions" }

        vm.handleIntent(ChatIntent.RefreshInbox)
        assertTrue(settle { vm.uiState.value.inboxRefresh.lastSucceededAt != null })
        assertTrue(
            "requests=$requests",
            requests.count { it == "/api/agents/hermes/sessions" } > before
        )
    }

    @Test
    fun refreshInboxFailureIncrementsErrorSerialAndKeepsSummaries() = runTest {
        val vm = viewModel(processor(agents = { Triple(HttpStatusCode.ServiceUnavailable, """{"success":false}""", emptyMap()) }))
        settle(millis = 300)
        val summariesBefore = vm.uiState.value.inboxSummaries

        vm.handleIntent(ChatIntent.RefreshInbox)
        assertTrue(settle { vm.uiState.value.inboxRefresh.errorSerial == 1 })
        val refresh = vm.uiState.value.inboxRefresh
        assertFalse(refresh.refreshing)
        assertEquals("Gateway is unavailable (HTTP 503)", refresh.error)
        assertEquals(summariesBefore, vm.uiState.value.inboxSummaries)

        vm.handleIntent(ChatIntent.RefreshInbox)
        assertTrue(settle { vm.uiState.value.inboxRefresh.errorSerial == 2 })
    }

    @Test
    fun refreshInboxRateLimitedShowsWait() = runTest {
        val vm = viewModel(
            processor(agents = {
                Triple(
                    HttpStatusCode.TooManyRequests,
                    """{"success":false,"code":"RATE_LIMITED","retryAfterSeconds":120}""",
                    mapOf(HttpHeaders.RetryAfter to "120")
                )
            })
        )
        settle(millis = 300)
        vm.handleIntent(ChatIntent.RefreshInbox)
        assertTrue(settle { vm.uiState.value.inboxRefresh.errorSerial == 1 })
        // Same copy as T6's background rate-limit message (one wording per failure).
        assertEquals("Too many requests. Try again in 2 min.", vm.uiState.value.inboxRefresh.error)
    }

    @Test
    fun refreshInboxNetworkFailureReportsNoConnection() = runTest {
        val vm = viewModel(processor(agents = { throw java.io.IOException("socket closed") }))
        settle(millis = 300)
        vm.handleIntent(ChatIntent.RefreshInbox)
        assertTrue(settle { vm.uiState.value.inboxRefresh.errorSerial == 1 })
        assertEquals("No connection to the Gateway", vm.uiState.value.inboxRefresh.error)
    }

    @Test
    fun refreshInboxUnreadableBodyIsNotReportedAsNoConnection() = runTest {
        // A 200 from a captive portal or proxy: the Gateway path was reached, the body is not JSON.
        val vm = viewModel(
            processor(agents = { Triple(HttpStatusCode.OK, "<html><body>Sign in</body></html>", emptyMap()) })
        )
        settle(millis = 300)
        vm.handleIntent(ChatIntent.RefreshInbox)
        assertTrue(settle { vm.uiState.value.inboxRefresh.errorSerial == 1 })
        assertEquals("Unexpected response from the Gateway", vm.uiState.value.inboxRefresh.error)
    }

    @Test
    fun refreshInboxIsSingleFlight() = runTest {
        val gate = CompletableDeferred<Unit>()
        val vm = viewModel(processor(agents = { gate.await(); Triple(HttpStatusCode.OK, agentsJson, emptyMap()) }))
        settle(millis = 300)
        val before = agentListCount()

        vm.handleIntent(ChatIntent.RefreshInbox)
        vm.handleIntent(ChatIntent.RefreshInbox)
        settle(millis = 200)
        vm.handleIntent(ChatIntent.RefreshInbox)
        gate.complete(Unit)
        assertTrue(settle { vm.uiState.value.inboxRefresh.lastSucceededAt != null })
        settle(millis = 200)
        assertEquals(1, agentListCount() - before)
    }

    @Test
    fun refreshAgentsDoesNotToggleChatIsLoading() = runTest {
        val gate = CompletableDeferred<Unit>()
        val vm = viewModel(processor(agents = { gate.await(); Triple(HttpStatusCode.OK, agentsJson, emptyMap()) }))
        settle(millis = 300)

        vm.handleIntent(ChatIntent.RefreshAgents)
        assertTrue(settle { vm.uiState.value.agentsRefresh.refreshing })
        assertFalse(vm.uiState.value.isLoading)
        gate.complete(Unit)
        assertTrue(settle { vm.uiState.value.agentsRefresh.lastSucceededAt != null })
        assertFalse(vm.uiState.value.isLoading)
        assertFalse(vm.uiState.value.inboxRefresh.refreshing)
    }
}
