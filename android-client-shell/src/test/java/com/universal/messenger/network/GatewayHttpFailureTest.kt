package com.universal.messenger.network

import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GatewayHttpFailureTest {
    private suspend fun failureFor(
        status: HttpStatusCode,
        body: String,
        vararg headers: Pair<String, List<String>>
    ): GatewayHttpFailure? {
        val client = createGatewayTestClient {
            respond(
                content = body,
                status = status,
                headers = headersOf(HttpHeaders.ContentType to listOf("application/json"), *headers)
            )
        }
        val error = runCatching { client.get("http://localhost/api/chat/stream") }.exceptionOrNull()
            ?: error("expected a failure")
        return GatewayHttpFailure.from(error, nowMillis = 0L)
    }

    @Test
    fun rateLimitedResponseUsesHeaderAndBody() = runTest {
        val failure = failureFor(
            HttpStatusCode.TooManyRequests,
            """{"success":false,"error":"Too many requests.","code":"RATE_LIMITED","policy":"chat-stream","retryAfterSeconds":99,"requestId":"req_1"}""",
            HttpHeaders.RetryAfter to listOf("27"),
            "RateLimit" to listOf("\"api\"; r=88; t=640", "\"chat-stream\"; r=0; t=27")
        )
        assertEquals(GatewayHttpFailure.RateLimited(27_000L, "chat-stream", "req_1"), failure)
    }

    @Test
    fun bodyOnlyUnavailableUsesRetryAfterSeconds() = runTest {
        val failure = failureFor(
            HttpStatusCode.ServiceUnavailable,
            """{"success":false,"code":"HERMES_RPC_UNAVAILABLE","retryAfterSeconds":15,"requestId":"req_2"}"""
        )
        assertEquals(GatewayHttpFailure.Unavailable(15_000L, "HERMES_RPC_UNAVAILABLE", "req_2"), failure)
    }

    @Test
    fun rateLimitWindowIsTheLastFallback() = runTest {
        val failure = failureFor(
            HttpStatusCode.TooManyRequests,
            "not json",
            "RateLimit" to listOf("\"chat-stream\"; r=0; t=9")
        )
        assertEquals(GatewayHttpFailure.RateLimited(9_000L, "chat-stream", null), failure)
    }

    @Test
    fun serverErrorAndConflictAreOther() = runTest {
        assertEquals(GatewayHttpFailure.Other(500), failureFor(HttpStatusCode.InternalServerError, "{}"))
        assertEquals(
            GatewayHttpFailure.Other(422),
            failureFor(HttpStatusCode.UnprocessableEntity, """{"code":"CLIENT_REQUEST_ID_CONFLICT"}""")
        )
    }

    @Test
    fun nonHttpExceptionIsNotClassified() = runTest {
        assertNull(GatewayHttpFailure.from(java.io.IOException("reset")))
    }
}
