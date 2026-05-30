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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.Serializable

@Serializable
data class ConnectedAgentDto(
    val agentId: String,
    val name: String,
    val avatarUrl: String = "",
    val description: String = "",
    val endpoint: String,
    val type: String = "hermes",
    val status: String = "connected",
    val capabilities: List<String> = emptyList(),
    val validatedAt: String = ""
)

@Serializable
data class AgentListResponse(
    val agents: List<ConnectedAgentDto> = emptyList()
)

@Serializable
data class AgentCommandArgDto(
    val name: String,
    val description: String = "",
    val type: String = "string",
    val required: Boolean = false
)

@Serializable
data class AgentCommandDto(
    val name: String,
    val description: String,
    val args: List<AgentCommandArgDto> = emptyList(),
    val scope: List<String> = emptyList()
)

@Serializable
data class AgentCommandListResponse(
    val agentId: String,
    val commands: List<AgentCommandDto> = emptyList()
)

@Serializable
data class SlashCommandRequest(
    val sessionId: String,
    val command: String,
    val args: Map<String, String> = emptyMap(),
    val rawText: String
)

@Serializable
data class SlashCommandResponse(
    val success: Boolean,
    val text: String? = null,
    val error: String? = null,
    val prompt: String? = null
)

@Serializable
data class ConnectAgentResponse(
    val success: Boolean,
    val agent: ConnectedAgentDto? = null,
    val error: String? = null
)

@Serializable
data class VaultPairingRequest(
    val label: String,
    val agentType: String,
    val capabilities: List<String> = emptyList()
)

@Serializable
data class VaultPairingUpdateRequest(
    val label: String,
    val agentType: String,
    val capabilities: List<String> = emptyList()
)

@Serializable
data class VaultPairingTokenDto(
    val tokenId: String,
    val label: String,
    val secret: String = "",
    val agentType: String,
    val capabilities: List<String> = emptyList(),
    val createdAt: Long,
    val claimedAt: Long? = null,
    val revokedAt: Long? = null
)

@Serializable
data class VaultPairingTokenListResponse(
    val tokens: List<VaultPairingTokenDto> = emptyList()
)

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
    private val agentsUrl: String = DEFAULT_GATEWAY_AGENTS_URL,
    private val fallbackSource: MockStreamSource = MockStreamSource()
) {
    private val selectedMode: StreamSourceMode
        get() = if (useMockStream) StreamSourceMode.LOCAL_MOCK else streamMode

    /**
     * Streams agent frames from deterministic local mock by default. Gateway SSE
     * remains optional and degrades to the same local frame contract when unavailable.
     */
    fun streamAgentEvents(prompt: String, agentId: String = "hermes", sessionId: String = "default"): Flow<AgentFrame> {
        val source: StreamSource = when (selectedMode) {
            StreamSourceMode.LOCAL_MOCK -> fallbackSource
            StreamSourceMode.GATEWAY_WITH_FALLBACK -> GatewaySseStreamSource(
                client = client,
                json = json,
                url = gatewayUrl,
                agentId = agentId,
                sessionId = sessionId,
                fallback = fallbackSource,
                strict = false
            )
            StreamSourceMode.GATEWAY_STRICT -> GatewaySseStreamSource(
                client = client,
                json = json,
                url = gatewayUrl,
                agentId = agentId,
                sessionId = sessionId,
                fallback = fallbackSource,
                strict = true
            )
        }
        return source.stream(prompt)
    }

    fun mockAgentEvents(prompt: String): Flow<AgentFrame> = fallbackSource.stream(prompt)

    suspend fun listConnectedAgents(): List<ConnectedAgentDto> =
        client.get(agentsUrl).body<AgentListResponse>().agents

    suspend fun listAgentCommands(agentId: String): List<AgentCommandDto> {
        var lastError: Throwable? = null
        for (baseUrl in candidateAgentsUrls()) {
            try {
                return client.get("$baseUrl/$agentId/commands").body<AgentCommandListResponse>().commands
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Unable to load slash commands.")
    }

    suspend fun executeSlashCommand(
        agentId: String,
        sessionId: String,
        command: String,
        rawText: String,
        args: Map<String, String> = emptyMap()
    ): String {
        var response: SlashCommandResponse? = null
        var lastError: Throwable? = null
        for (baseUrl in candidateAgentsUrls()) {
            try {
                response = client.post("$baseUrl/$agentId/commands/execute") {
                    contentType(ContentType.Application.Json)
                    setBody(
                        SlashCommandRequest(
                            sessionId = sessionId,
                            command = command,
                            args = args,
                            rawText = rawText
                        )
                    )
                }.body()
                break
            } catch (error: Throwable) {
                lastError = error
            }
        }
        response ?: throw lastError ?: IllegalStateException("Slash command failed.")
        if (!response.success) {
            throw IllegalStateException(response.error ?: "Slash command failed.")
        }
        return response.text ?: response.prompt ?: "Command /$command completed."
    }

    private fun candidateAgentsUrls(): List<String> =
        if (agentsUrl.contains("10.0.2.2")) {
            listOf(agentsUrl, agentsUrl.replace("10.0.2.2", "127.0.0.1"))
        } else {
            listOf(agentsUrl)
        }

    suspend fun connectAgent(name: String, endpoint: String, apiKey: String): ConnectedAgentDto {
        val response: ConnectAgentResponse = client.post("$agentsUrl/connect") {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("name", name)
                put("endpoint", endpoint)
                put("apiKey", apiKey)
            })
        }.body()
        if (!response.success || response.agent == null) {
            throw IllegalStateException(response.error ?: "Unable to connect agent.")
        }
        return response.agent
    }

    suspend fun sendUiAction(agentId: String, sessionId: String, action: String, payload: Map<String, String>): String {
        try {
            val response: String = client.post(DEFAULT_GATEWAY_ACTION_URL) {
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("agentId", agentId)
                    put("sessionId", sessionId)
                    put("action", action)
                    putJsonObject("payload") {
                        payload.forEach { (key, value) ->
                            put(key, value)
                        }
                    }
                })
            }.body()
            return runCatching {
                json.parseToJsonElement(response)
                    .jsonObject["text"]
                    ?.jsonPrimitive
                    ?.contentOrNull
            }.getOrNull() ?: response
        } catch (e: Exception) {
            System.err.println("Network error sending UI action: ${e.message}")
            throw e
        }
    }

    suspend fun createPairingToken(
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto {
        val response = client.post("http://10.0.2.2:3000/api/vault/pairing-tokens") {
            contentType(ContentType.Application.Json)
            setBody(
                VaultPairingRequest(
                    label = label,
                    agentType = agentType,
                    capabilities = capabilities
                )
            )
        }
        return response.body()
    }

    suspend fun listPairingTokens(): List<VaultPairingTokenDto> =
        client.get("http://10.0.2.2:3000/api/vault/pairing-tokens").body<VaultPairingTokenListResponse>().tokens

    suspend fun revokePairingToken(tokenId: String) {
        client.post("http://10.0.2.2:3000/api/vault/revoke") {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("tokenId", tokenId)
            })
        }
    }

    suspend fun updatePairingToken(
        tokenId: String,
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto {
        val response = client.patch("http://10.0.2.2:3000/api/vault/pairing-tokens/$tokenId") {
            contentType(ContentType.Application.Json)
            setBody(
                VaultPairingUpdateRequest(
                    label = label,
                    agentType = agentType,
                    capabilities = capabilities
                )
            )
        }
        return response.body<JsonObject>().jsonObject["token"]?.let {
            json.decodeFromJsonElement(VaultPairingTokenDto.serializer(), it)
        } ?: error("Pairing token update response did not include token.")
    }

    suspend fun regeneratePairingToken(tokenId: String): VaultPairingTokenDto {
        val response = client.post("http://10.0.2.2:3000/api/vault/pairing-tokens/$tokenId/regenerate")
        return response.body<JsonObject>().jsonObject["token"]?.let {
            json.decodeFromJsonElement(VaultPairingTokenDto.serializer(), it)
        } ?: error("Pairing token regenerate response did not include token.")
    }

    companion object {
        private const val DEFAULT_GATEWAY_STREAM_URL = "http://10.0.2.2:3000/api/chat/stream"
        private const val DEFAULT_GATEWAY_ACTION_URL = "http://10.0.2.2:3000/api/chat/action"
        private const val DEFAULT_GATEWAY_AGENTS_URL = "http://10.0.2.2:3000/api/agents"
    }
}

private class GatewaySseStreamSource(
    private val client: HttpClient,
    private val json: Json,
    private val url: String,
    private val agentId: String,
    private val sessionId: String,
    private val fallback: MockStreamSource,
    private val strict: Boolean
) : StreamSource {
    override fun stream(prompt: String): Flow<AgentFrame> {
        val gatewayFlow = flow {
            client.sse(
                urlString = url,
                request = {
                    parameter("agentId", agentId)
                    parameter("sessionId", sessionId)
                    parameter("prompt", prompt)
                }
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
