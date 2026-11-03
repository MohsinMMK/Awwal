package com.universal.messenger.network

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class StreamProcessorRewindTest {
    @Test
    fun postsTheContractRequestAndDecodesTheResult() = runTest {
        var captured: HttpRequestData? = null
        val processor = processor { request ->
            captured = request
            respondJson(
                HttpStatusCode.OK,
                """{"success":true,"sessionId":"stored/1","rewoundTurns":1,"prefill":"hello","notice":"↶ Undid 1 turn (2 message(s))."}"""
            )
        }

        val result = processor.rewindHermesSession("stored/1", "hermes_user_9", "rw_0123456789")

        val request = requireNotNull(captured)
        assertEquals("POST", request.method.value)
        assertEquals("/api/agents/hermes/sessions/stored%2F1/rewind", request.url.encodedPath)
        val body = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
        assertEquals(1, body.getValue("turns").jsonPrimitive.int)
        assertEquals("hermes_user_9", body.getValue("expectedLastUserMessageId").jsonPrimitive.content)
        assertEquals("rw_0123456789", body.getValue("clientRequestId").jsonPrimitive.content)
        assertEquals(setOf("turns", "expectedLastUserMessageId", "clientRequestId"), body.keys)
        assertTrue(result.success)
        assertEquals("hello", result.prefill)
        assertEquals("stored/1", result.sessionId)
    }

    @Test
    fun mapsGatewayErrorCodesToTypedExceptions() = runTest {
        val cases = listOf(
            Triple(HttpStatusCode.Conflict, "SESSION_BUSY", HermesRewindException.Busy::class),
            Triple(HttpStatusCode.Conflict, "TRANSCRIPT_DIVERGED", HermesRewindException.Diverged::class),
            Triple(HttpStatusCode.Conflict, "NOTHING_TO_UNDO", HermesRewindException.NothingToUndo::class),
            Triple(HttpStatusCode.NotImplemented, "REWIND_UNSUPPORTED", HermesRewindException.Unsupported::class),
            Triple(HttpStatusCode.BadGateway, "REWIND_FAILED", HermesRewindException.Unavailable::class),
            Triple(HttpStatusCode.ServiceUnavailable, "HISTORY_UNAVAILABLE", HermesRewindException.Unavailable::class),
            Triple(HttpStatusCode.NotFound, "SESSION_NOT_FOUND", HermesRewindException.Unavailable::class)
        )
        cases.forEach { (status, code, expected) ->
            val processor = processor {
                respondJson(status, """{"success":false,"error":"Safe text for $code","code":"$code"}""")
            }
            try {
                processor.rewindHermesSession("stored", "u1", "rw_0123456789")
                fail("Expected $expected for $code")
            } catch (error: HermesRewindException) {
                assertEquals(code, expected, error::class)
                assertEquals("Safe text for $code", error.message)
            }
        }
    }

    @Test
    fun unreadableBodiesFallBackToTheStatus() = runTest {
        val unsupported = processor { respondJson(HttpStatusCode.NotImplemented, "not json") }
        val unavailable = processor { respondJson(HttpStatusCode.ServiceUnavailable, "") }

        assertTrue(runCatching { unsupported.rewindHermesSession("s", "u", "rw_0123456789") }
            .exceptionOrNull() is HermesRewindException.Unsupported)
        assertTrue(runCatching { unavailable.rewindHermesSession("s", "u", "rw_0123456789") }
            .exceptionOrNull() is HermesRewindException.Unavailable)
    }

    @Test
    fun transportFailureIsUnavailable() = runTest {
        val processor = processor { throw java.io.IOException("connection reset") }

        val error = runCatching { processor.rewindHermesSession("s", "u", "rw_0123456789") }.exceptionOrNull()

        assertTrue(error is HermesRewindException.Unavailable)
    }

    private fun processor(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData
    ): StreamProcessor = StreamProcessor(client = createGatewayTestClient(handler), json = createGatewayTestJson())

    private fun MockRequestHandleScope.respondJson(status: HttpStatusCode, body: String): HttpResponseData = respond(
        content = body,
        status = status,
        headers = headersOf(HttpHeaders.ContentType, "application/json")
    )
}
