package com.universal.messenger.network

import com.universal.messenger.model.FrameType
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.plugins.sse.SSE
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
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
    fun streamFallsBackToMockWhenGatewayFailsAndStrictIsFalse() = runTest {
        val client = HttpClient(MockEngine { error("gateway down") }) {
            install(SSE)
        }
        val source = GatewaySseStreamSource(
            client = client,
            json = json,
            url = "https://gateway.example/api/chat/stream",
            agentId = "hermes",
            sessionId = "default",
            fallback = MockStreamSource(firstDelayMs = 0, frameDelayMs = 0, clock = { "fallback" }),
            strict = false
        )

        val frame = source.stream("hello").first()

        assertEquals(FrameType.THOUGHT_FRAME, frame.type)
        assertEquals("fallback", frame.timestamp)
    }
}
