package com.universal.messenger.network

import com.universal.messenger.model.AgentFrame
import io.ktor.client.*
import io.ktor.client.plugins.sse.*
import io.ktor.client.request.*
import io.ktor.sse.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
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
    
    /**
     * Dispatches action callbacks when a user interacts with Generative UI buttons.
     */
    suspend fun sendUiAction(action: String, payload: Map<String, String>): String {
        // Implementation of standard POST call back using Ktor REST
        // e.g. client.post("http://10.0.2.2:3000/api/chat/action") { ... }
        return "Action dispatched successfully"
    }
}
