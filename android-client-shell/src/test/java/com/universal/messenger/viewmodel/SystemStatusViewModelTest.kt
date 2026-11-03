package com.universal.messenger.viewmodel

import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.SystemStatusFailure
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** T5-F5: system status state in the ViewModel. */
class SystemStatusViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val statusRequests = CopyOnWriteArrayList<String>()

    private fun fixture(): String =
        requireNotNull(javaClass.classLoader?.getResource("system-status-ok.json")).readText()

    /** Each `GET /api/system/status` takes the next scripted response (status, body, headers). */
    private fun processor(
        responses: suspend (call: Int) -> Triple<HttpStatusCode, String, Map<String, String>>
    ) = StreamProcessor(
        client = createGatewayTestClient { request ->
            val path = request.url.encodedPath
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            if (path == "/api/system/status") {
                statusRequests += request.url.host
                val (status, body, extra) = responses(statusRequests.size)
                respond(
                    body,
                    status,
                    headersOf(
                        *(listOf(HttpHeaders.ContentType to listOf("application/json")) +
                            extra.map { (k, v) -> k to listOf(v) }).toTypedArray()
                    )
                )
            } else {
                respond("""{"hermes":{"bridgeReady":true},"agents":[]}""", HttpStatusCode.OK, json)
            }
        },
        json = createGatewayTestJson()
    )

    private fun viewModel(processor: StreamProcessor) = mainDispatcherRule.track(ChatViewModel(
        streamProcessor = processor,
        gatewayAuthProvider = com.universal.messenger.network.GatewayAuthProvider(),
        chatDao = FakeChatDao()
    ))

    private fun TestScope.settle(millis: Long = 2_000, predicate: () -> Boolean = { false }): Boolean {
        val deadline = System.currentTimeMillis() + millis
        do {
            runCurrent()
            if (predicate()) return true
            Thread.sleep(5)
        } while (System.currentTimeMillis() < deadline)
        return predicate()
    }

    private val okResponse get() = Triple(HttpStatusCode.OK, fixture(), emptyMap<String, String>())

    @Test
    fun refreshLoadsStatus() = runTest {
        val vm = viewModel(processor { okResponse })
        settle(millis = 200)
        vm.handleIntent(ChatIntent.RefreshSystemStatus)
        assertTrue(settle { vm.uiState.value.systemStatus.status != null })
        val state = vm.uiState.value.systemStatus
        assertEquals("ok", state.status?.status)
        assertEquals(false, state.loading)
        assertNull(state.failure)
        assertTrue(state.fetchedAt != null)
    }

    @Test
    fun refreshIsSingleFlight() = runTest {
        val gate = CompletableDeferred<Unit>()
        val vm = viewModel(processor { gate.await(); okResponse })
        settle(millis = 200)
        vm.handleIntent(ChatIntent.RefreshSystemStatus)
        vm.handleIntent(ChatIntent.RefreshSystemStatus)
        assertTrue(settle { vm.uiState.value.systemStatus.loading })
        vm.handleIntent(ChatIntent.RefreshSystemStatus)
        gate.complete(Unit)
        assertTrue(settle { vm.uiState.value.systemStatus.status != null })
        settle(millis = 200)
        assertEquals(1, statusRequests.size)
    }

    @Test
    fun failureKeepsStaleData() = runTest {
        val vm = viewModel(processor { call ->
            if (call == 1) okResponse else Triple(HttpStatusCode.ServiceUnavailable, """{"success":false}""", emptyMap())
        })
        settle(millis = 200)
        vm.handleIntent(ChatIntent.RefreshSystemStatus)
        assertTrue(settle { vm.uiState.value.systemStatus.status != null })
        vm.handleIntent(ChatIntent.RefreshSystemStatus)
        assertTrue(settle { vm.uiState.value.systemStatus.failureSerial == 1 })
        val state = vm.uiState.value.systemStatus
        assertEquals("ok", state.status?.status)
        assertEquals(SystemStatusFailure.Unavailable(503, null), state.failure)
    }

    @Test
    fun rateLimitedSetsRetryNotBefore() = runTest {
        val vm = viewModel(processor {
            Triple(HttpStatusCode.TooManyRequests, """{"success":false}""", mapOf(HttpHeaders.RetryAfter to "60"))
        })
        settle(millis = 200)
        val before = System.currentTimeMillis()
        vm.handleIntent(ChatIntent.RefreshSystemStatus)
        assertTrue(settle { vm.uiState.value.systemStatus.failureSerial == 1 })
        val state = vm.uiState.value.systemStatus
        assertEquals(SystemStatusFailure.RateLimited(60), state.failure)
        val notBefore = requireNotNull(state.retryNotBefore)
        assertTrue(notBefore >= before + 59_000 && notBefore <= System.currentTimeMillis() + 60_000)

        vm.handleIntent(ChatIntent.RefreshSystemStatus)
        settle(millis = 300)
        assertEquals(1, statusRequests.size)
    }

    @Test
    fun gatewaySwitchResetsStatus() = runTest {
        val vm = viewModel(processor { okResponse })
        settle(millis = 200)
        vm.handleIntent(ChatIntent.RefreshSystemStatus)
        assertTrue(settle { vm.uiState.value.systemStatus.status != null })

        val revisionBefore = vm.uiState.value.systemStatus.gatewayRevision
        vm.handleIntent(ChatIntent.UpdateGatewayBaseUrl("http://localhost:3999"))
        assertTrue(settle { vm.uiState.value.gatewayBaseUrl.startsWith("http://localhost:3999") })
        val state = vm.uiState.value.systemStatus
        assertEquals(SystemStatusUiState(gatewayRevision = state.gatewayRevision), state)
        assertTrue(state.gatewayRevision > revisionBefore)
    }

    /** Reconnect re-pairs the same URL with new credentials: the screen must be told to reload. */
    @Test
    fun sameUrlCredentialChangeBumpsRevision() = runTest {
        val vm = viewModel(processor { okResponse })
        settle(millis = 200)
        vm.handleIntent(ChatIntent.RefreshSystemStatus)
        assertTrue(settle { vm.uiState.value.systemStatus.status != null })
        val url = vm.uiState.value.gatewayBaseUrl
        val revisionBefore = vm.uiState.value.systemStatus.gatewayRevision

        vm.handleIntent(ChatIntent.UpdateGatewayApiKey("rotated-key"))
        assertTrue(settle { vm.uiState.value.systemStatus.gatewayRevision > revisionBefore })
        assertEquals(url, vm.uiState.value.gatewayBaseUrl)
        assertNull(vm.uiState.value.systemStatus.status)
    }
}
