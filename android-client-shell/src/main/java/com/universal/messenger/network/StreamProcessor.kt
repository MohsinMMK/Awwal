package com.universal.messenger.network

import com.universal.messenger.model.AgentFrame
import com.universal.messenger.model.FrameType
import io.ktor.client.*
import io.ktor.client.plugins.sse.*
import io.ktor.client.request.*
import io.ktor.sse.*
import io.ktor.client.call.body
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

class StreamProcessor(
    private val client: HttpClient,
    private val json: Json,
    private val useMockStream: Boolean = false
) {
    /**
     * Establishes a Server-Sent Events connection to the Gateway Orchestrator
     * and streams incoming agent frames in real-time.
     */
    fun streamAgentEvents(prompt: String): Flow<AgentFrame> = if (useMockStream) {
        mockAgentEvents(prompt)
    } else flow {
        try {
            // Using Ktor 3.0+ native sse client plug-in structure
            client.sse(
                urlString = "http://10.0.2.2:3000/api/chat/stream", // Localhost maps to 10.0.2.2 inside Android Emulator
                request = {
                    parameter("prompt", prompt)
                }
            ) {
                incoming.collect { sseEvent: ServerSentEvent ->
                    val eventData = sseEvent.data
                    if (!eventData.isNullOrBlank()) {
                        try {
                            val frame = json.decodeFromString<AgentFrame>(eventData)
                            emit(frame)
                        } catch (e: Exception) {
                            // Log parser exception or handle corrupted frames
                            System.err.println("Failed to parse SSE frame: ${e.message}")
                        }
                    }
                }
            }
        } catch (e: IOException) {
            System.err.println("Network error establishing SSE stream: ${e.message}")
            throw e
        }
    }

    fun mockAgentEvents(prompt: String): Flow<AgentFrame> = flow {
        mockResponseFor(prompt).split(" ").filter { it.isNotBlank() }.forEachIndexed { index, token ->
            delay(if (index == 0) 120L else 42L)
            emit(
                AgentFrame(
                    type = FrameType.TEXT_FRAME,
                    timestamp = System.currentTimeMillis().toString(),
                    payload = buildJsonObject { put("text", token) }
                )
            )
        }
    }

    private fun mockResponseFor(prompt: String): String {
        val normalized = prompt.lowercase()
        return when {
            "flight" in normalized || "itinerary" in normalized -> "Scanning routes now — found nonstop JFK to LAX options, checking cabin fit and arrival windows."
            "budget" in normalized || "expense" in normalized -> "Reading expense context — streaming category totals, variance flags, and next best savings move."
            "email" in normalized || "receipt" in normalized -> "Searching inbox — matching receipt threads, vendor names, and follow-up actions as they arrive."
            else -> "Working on it — gathering context, ranking likely actions, and drafting concise next steps for Hermes."
        }
    }
    
    suspend fun sendUiAction(action: String, payload: Map<String, String>): String {
        try {
            val response: String = client.post("http://10.0.2.2:3000/api/chat/action") {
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
}
