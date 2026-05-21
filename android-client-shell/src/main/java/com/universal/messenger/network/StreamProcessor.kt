package com.universal.messenger.network

import com.universal.messenger.model.AgentFrame
import io.ktor.client.*
import io.ktor.client.plugins.sse.*
import io.ktor.client.request.*
import io.ktor.sse.*
import io.ktor.client.call.body
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException

class StreamProcessor(
    private val client: HttpClient,
    private val json: Json
) {
    /**
     * Establishes a Server-Sent Events connection to the Gateway Orchestrator
     * and streams incoming agent frames in real-time.
     */
    fun streamAgentEvents(prompt: String): Flow<AgentFrame> = flow {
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
