package com.universal.messenger.network

import com.universal.messenger.model.FrameType
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.plugins.sse.SSE
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class GatewaySseStreamSourceTest {
    private val json = Json { ignoreUnknownKeys = true }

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
