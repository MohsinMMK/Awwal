package com.universal.messenger.network

import com.universal.messenger.model.FrameType
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import io.ktor.client.plugins.sse.SSE
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GatewaySseStreamSourceTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun streamDecodesNamedSseEventsWithOptionalPayloadFields() = runTest {
        val frame = decodeAgentFrameEvent(
            json = json,
            eventName = "TEXT_FRAME",
            eventData = "{\"text\":\"Hello\",\"runId\":\"run-1\",\"final\":false}"
        )

        assertEquals(FrameType.TEXT_FRAME, frame?.type)
        assertEquals("Hello", frame?.payload?.get("text")?.toString()?.trim('"'))
        assertTrue(frame?.payload?.containsKey("runId") == true)
    }

    @Test
    fun chatStreamRequestPostsPromptAsJsonBodyInsteadOfQueryString() {
        val longPrompt = "x".repeat(20_000)
        val request = HttpRequestBuilder().apply {
            url("https://gateway.example/api/chat/stream")
            applyChatStreamRequest(json, agentId = "hermes", sessionId = "session-1", prompt = longPrompt)
        }

        assertEquals(HttpMethod.Post, request.method)
        assertTrue(request.url.parameters.isEmpty())
        val content = request.body as TextContent
        assertEquals(ContentType.Application.Json, content.contentType)
        val body = json.parseToJsonElement(content.text).jsonObject
        assertEquals("hermes", body["agentId"]?.jsonPrimitive?.content)
        assertEquals("session-1", body["sessionId"]?.jsonPrimitive?.content)
        assertEquals(longPrompt, body["prompt"]?.jsonPrimitive?.content)
    }

    @Test
    fun chatStreamRequestCarriesClientRequestIdOnlyWhenGiven() {
        fun bodyFor(clientRequestId: String?) = HttpRequestBuilder().apply {
            url("https://gateway.example/api/chat/stream")
            applyChatStreamRequest(json, "hermes", "session-1", "hi", clientRequestId)
        }.let { json.parseToJsonElement((it.body as TextContent).text).jsonObject }

        assertEquals("hermes_session-1_abc12345", bodyFor("hermes_session-1_abc12345")["clientRequestId"]?.jsonPrimitive?.content)
        assertTrue(!bodyFor(null).containsKey("clientRequestId"))
    }

    @Test
    fun streamPropagatesGatewayFailureWithoutFabricatingFrames() = runTest {
        val client = HttpClient(MockEngine { error("gateway down") }) {
            install(SSE)
        }
        val source = GatewaySseStreamSource(
            client = client,
            json = json,
            url = "https://gateway.example/api/chat/stream",
            agentId = "hermes",
            sessionId = "default"
        )

        val failure = runCatching { source.stream("hello").first() }.exceptionOrNull()

        assertTrue(failure != null)
    }
}
