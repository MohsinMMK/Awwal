package com.universal.messenger.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** `HttpRequestRetry` policy installed by [GatewayHttpClientFactory] (RFC 9110 §9.2.2). */
class GatewayHttpRetryTest {
    private val json = createGatewayTestJson()
    private val delays = mutableListOf<Long>()

    private fun client(calls: AtomicInteger, responder: (Int) -> Pair<HttpStatusCode, String?>) =
        GatewayHttpClientFactory.create(
            json = json,
            engine = MockEngine { _ ->
                val (status, retryAfter) = responder(calls.incrementAndGet())
                respond(
                    content = "{}",
                    status = status,
                    headers = if (retryAfter == null) {
                        headersOf(HttpHeaders.ContentType, "application/json")
                    } else {
                        headersOf(
                            HttpHeaders.ContentType to listOf("application/json"),
                            HttpHeaders.RetryAfter to listOf(retryAfter)
                        )
                    }
                )
            },
            retryDelay = { delays += it }
        )

    @Test
    fun getRetriesShortRateLimitThenSucceeds() = runTest {
        val calls = AtomicInteger()
        val client = client(calls) { n ->
            if (n == 1) HttpStatusCode.TooManyRequests to "1" else HttpStatusCode.OK to null
        }
        client.get("http://localhost/api/agents")
        assertEquals(2, calls.get())
        assertEquals(1, delays.size)
        assertTrue("delay honours Retry-After: $delays", delays.single() in 1_000L until 1_250L)
    }

    @Test
    fun getDoesNotRetryLongWait() = runTest {
        val calls = AtomicInteger()
        val client = client(calls) { HttpStatusCode.TooManyRequests to "30" }
        val error = runCatching { client.get("http://localhost/api/agents") }.exceptionOrNull()
        assertTrue(error is ClientRequestException)
        assertEquals(1, calls.get())
    }

    @Test
    fun postIsNeverRetried() = runTest {
        val calls = AtomicInteger()
        val client = client(calls) { HttpStatusCode.TooManyRequests to "1" }
        runCatching { client.post("http://localhost/api/chat/stream") }
        assertEquals(1, calls.get())
    }

    @Test
    fun setupEndpointsAreNeverReplayed() = runTest {
        val calls = AtomicInteger()
        val client = client(calls) { HttpStatusCode.ServiceUnavailable to "1" }
        runCatching { client.get("http://localhost/api/setup/codes/abcdef") }
        assertEquals(1, calls.get())
    }

    @Test
    fun repeatedUnavailableStopsAfterTwoRetries() = runTest {
        val calls = AtomicInteger()
        val client = client(calls) { HttpStatusCode.ServiceUnavailable to null }
        val error = runCatching { client.get("http://localhost/api/agents") }.exceptionOrNull()
        assertTrue(error is ServerResponseException)
        assertEquals(3, calls.get())
    }

    @Test
    fun connectionExceptionsAreNotRetried() = runTest {
        val calls = AtomicInteger()
        val client = GatewayHttpClientFactory.create(
            json = json,
            engine = MockEngine { calls.incrementAndGet(); throw java.io.IOException("refused") },
            retryDelay = { delays += it }
        )
        runCatching { client.get("http://localhost/api/agents") }
        assertEquals(1, calls.get())
    }
}
