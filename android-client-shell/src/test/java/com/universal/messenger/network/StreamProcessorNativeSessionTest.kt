package com.universal.messenger.network

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamProcessorNativeSessionTest {
    @Test
    fun listsCanonicalStoredSessionsWithExternalSource() = runTest {
        val processor = processor { request ->
            assertEquals("/api/agents/hermes/sessions", request.url.encodedPath)
            respondJson(
                """{"sessions":[{"agentId":"hermes","sessionId":"stored/telegram:42","title":"Telegram chat","source":"telegram","createdAt":"2026-07-16T10:00:00Z","isRemote":true,"canDelete":false}]}"""
            )
        }

        val session = processor.listHermesSessions().single()

        assertEquals("stored/telegram:42", session.sessionId)
        assertEquals("telegram", session.source)
        assertTrue(session.isRemote)
        assertFalse(session.canDelete)
    }

    @Test
    fun createsAndActivatesUsingReturnedStoredSessionId() = runTest {
        var call = 0
        val processor = processor { request ->
            call++
            when (call) {
                1 -> {
                    assertEquals("POST", request.method.value)
                    assertEquals("/api/agents/hermes/sessions", request.url.encodedPath)
                    respondJson("""{"session":{"sessionId":"stored-new","agentId":"hermes","source":"awwal"}}""")
                }
                else -> {
                    assertEquals("/api/agents/hermes/sessions/stored-new/activate", request.url.encodedPath)
                    respondJson("""{"session":{"sessionId":"stored-new","agentId":"hermes","source":"awwal"}}""")
                }
            }
        }

        val created = processor.createHermesSession("New chat")
        val activated = processor.activateHermesSession(created.sessionId)

        assertEquals("stored-new", activated.sessionId)
    }

    @Test
    fun decodesPagedHistoryAndDynamicCompletions() = runTest {
        val processor = processor { request ->
            when {
                request.url.encodedPath.endsWith("/messages") -> {
                    assertEquals("20", request.url.parameters["offset"])
                    assertEquals("200", request.url.parameters["limit"])
                    respondJson(
                        """{"sessionId":"stored","messages":[{"id":"m1","role":"assistant","text":"Hello","createdAt":"2026-07-16T10:00:00Z"}],"nextOffset":21,"hasMore":true}"""
                    )
                }
                else -> {
                    assertEquals("stored", request.url.parameters["sessionId"])
                    assertEquals("/he", request.url.parameters["text"])
                    respondJson(
                        """{"items":[{"text":"/help","display":"/help","description":"Show help"}],"replaceFrom":0}"""
                    )
                }
            }
        }

        val history = processor.getHermesSessionMessages("stored", offset = 20)
        val completion = processor.completeAgentCommand("hermes", "stored", "/he")

        assertEquals("m1", history.messages.single().id)
        assertTrue(history.hasMore)
        assertEquals("/help", completion.items.single().text)
    }

    private fun processor(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData
    ): StreamProcessor {
        val json = createGatewayTestJson()
        return StreamProcessor(client = createGatewayTestClient(handler), json = json)
    }

    private fun MockRequestHandleScope.respondJson(body: String): HttpResponseData = respond(
        content = body,
        status = HttpStatusCode.OK,
        headers = headersOf(HttpHeaders.ContentType, "application/json")
    )
}
