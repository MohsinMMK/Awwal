package com.universal.messenger.network

import com.universal.messenger.model.AgentFrame
import io.ktor.client.*
import io.ktor.client.call.body
import io.ktor.client.plugins.sse.*
import io.ktor.client.request.*
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.sse.ServerSentEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

enum class StreamSourceMode {
    LOCAL_MOCK,
    GATEWAY_WITH_FALLBACK,
    GATEWAY_STRICT
}

class StreamProcessor(
    private val client: HttpClient,
    private val json: Json,
    private val useMockStream: Boolean = false,
    private val streamMode: StreamSourceMode = StreamSourceMode.LOCAL_MOCK,
    private val gatewayUrl: String = DEFAULT_GATEWAY_STREAM_URL,
    private val fallbackSource: MockStreamSource = MockStreamSource()
) {
    private val selectedMode: StreamSourceMode
        get() = if (useMockStream) StreamSourceMode.LOCAL_MOCK else streamMode

    /**
     * Streams agent frames from deterministic local mock by default. Gateway SSE
     * remains optional and degrades to the same local frame contract when unavailable.
     */
    fun streamAgentEvents(prompt: String): Flow<AgentFrame> {
        val source: StreamSource = when (selectedMode) {
            StreamSourceMode.LOCAL_MOCK -> fallbackSource
            StreamSourceMode.GATEWAY_WITH_FALLBACK -> GatewaySseStreamSource(
                client = client,
                json = json,
                url = gatewayUrl,
                fallback = fallbackSource,
                strict = false
            )
            StreamSourceMode.GATEWAY_STRICT -> GatewaySseStreamSource(
                client = client,
                json = json,
                url = gatewayUrl,
                fallback = fallbackSource,
                strict = true
            )
        }
        return source.stream(prompt)
    }

    fun mockAgentEvents(prompt: String): Flow<AgentFrame> = fallbackSource.stream(prompt)

    suspend fun sendUiAction(action: String, payload: Map<String, String>): String {
        try {
            val response: String = client.post(DEFAULT_GATEWAY_ACTION_URL) {
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("action", action)
                    putJsonObject("payload") {
                        payload.forEach { (key, value) ->
                            put(key, value)
                        }
                    }
                })
            }.body()
            return response
        } catch (e: Exception) {
            System.err.println("Network error sending UI action: ${e.message}")
            throw e
        }
    }

    companion object {
        private const val DEFAULT_GATEWAY_STREAM_URL = "http://10.0.2.2:3000/api/chat/stream"
        private const val DEFAULT_GATEWAY_ACTION_URL = "http://10.0.2.2:3000/api/chat/action"
    }
}

private class GatewaySseStreamSource(
    private val client: HttpClient,
    private val json: Json,
    private val url: String,
    private val fallback: MockStreamSource,
    private val strict: Boolean
) : StreamSource {
    override fun stream(prompt: String): Flow<AgentFrame> {
        val gatewayFlow = flow {
            client.sse(
                urlString = url,
                request = { parameter("prompt", prompt) }
            ) {
                incoming.collect { sseEvent: ServerSentEvent ->
                    val eventData = sseEvent.data
                    if (!eventData.isNullOrBlank()) {
                        val frame = json.decodeFromString<AgentFrame>(eventData)
                        emit(frame)
                    }
                }
            }
        }

        return if (strict) {
            gatewayFlow
        } else {
            gatewayFlow.catch { error ->
                System.err.println("Gateway stream unavailable; using local mock stream: ${error.message}")
                emitAll(fallback.stream(prompt))
            }
        }
    }
}
