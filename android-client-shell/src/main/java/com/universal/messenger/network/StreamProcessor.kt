package com.universal.messenger.network
import android.util.Log

import com.universal.messenger.model.AgentFrame
import io.ktor.client.*
import io.ktor.client.call.body
import io.ktor.client.plugins.sse.*
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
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
data class SetupDiscoverHermesDto(
    val bridgeEnabled: Boolean = false,
    val bridgeReady: Boolean = false,
    val upstreamHealthy: Boolean = false,
    val registered: Boolean = false,
    val agent: ConnectedAgentDto? = null,
    val bridgePath: String = "/agents/hermes"
)

@Serializable
data class SetupDiscoverResponse(
    val gatewayUrl: String = "",
    val hermes: SetupDiscoverHermesDto = SetupDiscoverHermesDto(),
    val agents: List<ConnectedAgentDto> = emptyList()
)

@Serializable
data class SetupConnectHermesResponse(
    val success: Boolean,
    val alreadyConnected: Boolean = false,
    val agent: ConnectedAgentDto? = null,
    val error: String? = null
)

@Serializable
data class SetupCodeRedeemResponse(
    val gatewayUrl: String,
    val gatewayApiKey: String,
    val agentId: String = "hermes",
    val connectHermes: Boolean = true
)

@Serializable
data class GatewayAttachmentUpload(
    val id: String,
    val displayName: String,
    val mimeType: String,
    val kind: String,
    val sizeBytes: Long,
    val dataBase64: String
)

@Serializable
data class ChatRequestCreateRequest(
    val agentId: String,
    val sessionId: String,
    val prompt: String,
    val attachments: List<GatewayAttachmentUpload> = emptyList()
)

@Serializable
data class ChatRequestCreateResponse(
    val requestId: String,
    val agentId: String = "",
    val sessionId: String = "",
    val attachmentCount: Int = 0,
    val expiresAt: Long = 0L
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

@Serializable
data class AuditEventDto(
    val id: String,
    val type: String,
    val timestamp: String,
    val actor: String = "gateway",
    val details: JsonObject = JsonObject(emptyMap())
)

@Serializable
data class AuditEventListResponse(
    val events: List<AuditEventDto> = emptyList()
)

enum class StreamSourceMode {
    LOCAL_MOCK,
    GATEWAY_WITH_FALLBACK,
    GATEWAY_STRICT
}

class StreamProcessor(
    private val client: HttpClient,
    private val json: Json,
    private val streamMode: StreamSourceMode = StreamSourceMode.LOCAL_MOCK,
    gatewayUrl: String = DEFAULT_GATEWAY_STREAM_URL,
    chatRequestsUrl: String = DEFAULT_GATEWAY_CHAT_REQUESTS_URL,
    agentsUrl: String = DEFAULT_GATEWAY_AGENTS_URL,
    actionUrl: String = DEFAULT_GATEWAY_ACTION_URL,
    vaultBaseUrl: String = DEFAULT_GATEWAY_VAULT_URL,
    private val fallbackSource: MockStreamSource = MockStreamSource()
) {
    private var gatewayUrl: String = gatewayUrl
    private var chatRequestsUrl: String = chatRequestsUrl
    private var agentsUrl: String = agentsUrl
    private var actionUrl: String = actionUrl
    private var vaultBaseUrl: String = vaultBaseUrl

    fun currentGatewayBaseUrl(): String = agentsUrl.removeSuffix("/api/agents")

    fun updateGatewayBaseUrl(baseUrl: String) {
        val endpoints = gatewayEndpoints(baseUrl)
        gatewayUrl = endpoints.streamUrl
        chatRequestsUrl = endpoints.chatRequestsUrl
        agentsUrl = endpoints.agentsUrl
        actionUrl = endpoints.actionUrl
        vaultBaseUrl = endpoints.vaultBaseUrl
    }

    suspend fun probeGatewayHealth(): Boolean {
        var lastError: Throwable? = null
        for (baseUrl in candidateGatewayUrls(agentsUrl).map { url ->
            url.removeSuffix("/api/agents").trimEnd('/')
        }.distinct()) {
            try {
                val discover = client.get("$baseUrl/api/setup/discover")
                if (discover.status.value in 200..299) {
                    return true
                }
            } catch (_: Throwable) {
                // Fall back to public web console health.
            }
            try {
                val response = client.get(baseUrl)
                if (response.status.value in 200..299) {
                    return true
                }
            } catch (error: Throwable) {
                lastError = error
            }
        }
        if (lastError != null) {
            Log.w("StreamProcessor", "Gateway health probe failed: ${lastError.message}")
        }
        return false
    }

    suspend fun fetchSetupDiscover(): SetupDiscoverResponse {
        var lastError: Throwable? = null
        for (baseUrl in candidateGatewayUrls(agentsUrl).map { it.removeSuffix("/api/agents").trimEnd('/') }.distinct()) {
            try {
                return client.get("$baseUrl/api/setup/discover").body()
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Unable to discover gateway setup.")
    }

    suspend fun connectHermesViaGateway(): ConnectedAgentDto {
        var lastError: Throwable? = null
        for (baseUrl in candidateGatewayUrls(agentsUrl).map { it.removeSuffix("/api/agents").trimEnd('/') }.distinct()) {
            try {
                val response: SetupConnectHermesResponse = client.post("$baseUrl/api/setup/connect-hermes").body()
                if (!response.success || response.agent == null) {
                    throw IllegalStateException(response.error ?: "Unable to connect Hermes.")
                }
                return response.agent
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Unable to connect Hermes.")
    }

    suspend fun redeemSetupCode(code: String, gatewayBaseHint: String = ""): SetupCodeRedeemResponse {
        val bases = buildList {
            if (gatewayBaseHint.isNotBlank()) add(gatewayBaseHint.trimEnd('/'))
            addAll(candidateGatewayUrls(agentsUrl).map { it.removeSuffix("/api/agents").trimEnd('/') })
        }.distinct()
        var lastError: Throwable? = null
        for (baseUrl in bases) {
            if (baseUrl.isBlank()) continue
            try {
                return client.get("$baseUrl/api/setup/codes/${code.trim()}").body()
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Setup code is invalid or expired.")
    }
    private val selectedMode: StreamSourceMode
        get() = streamMode

    /**
     * Streams agent frames from deterministic local mock by default. Gateway SSE
     * remains optional and degrades to the same local frame contract when unavailable.
     */
    fun streamAgentEvents(
        prompt: String,
        agentId: String = "hermes",
        sessionId: String = "default",
        requestId: String = ""
    ): Flow<AgentFrame> {
        val source: StreamSource = when (selectedMode) {
            StreamSourceMode.LOCAL_MOCK -> fallbackSource
            StreamSourceMode.GATEWAY_WITH_FALLBACK -> GatewaySseStreamSource(
                client = client,
                json = json,
                url = gatewayUrl,
                agentId = agentId,
                sessionId = sessionId,
                requestId = requestId,
                fallback = fallbackSource,
                strict = false
            )
            StreamSourceMode.GATEWAY_STRICT -> GatewaySseStreamSource(
                client = client,
                json = json,
                url = gatewayUrl,
                agentId = agentId,
                sessionId = sessionId,
                requestId = requestId,
                fallback = fallbackSource,
                strict = true
            )
        }
        return source.stream(prompt)
    }

    fun mockAgentEvents(prompt: String): Flow<AgentFrame> = fallbackSource.stream(prompt)

    suspend fun createChatRequest(
        agentId: String,
        sessionId: String,
        prompt: String,
        attachments: List<GatewayAttachmentUpload>
    ): ChatRequestCreateResponse =
        retryGatewayUrls({ candidateGatewayUrls(chatRequestsUrl) }) { url ->
            client.post(url) {
                contentType(ContentType.Application.Json)
                setBody(
                    ChatRequestCreateRequest(
                        agentId = agentId,
                        sessionId = sessionId,
                        prompt = prompt,
                        attachments = attachments
                    )
                )
            }.body()
        }

    suspend fun listConnectedAgents(): List<ConnectedAgentDto> =
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { url ->
            client.get(url).body<AgentListResponse>().agents
        }

    suspend fun listAgentCommands(agentId: String): List<AgentCommandDto> =
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { baseUrl ->
            client.get("$baseUrl/$agentId/commands").body<AgentCommandListResponse>().commands
        }

    suspend fun deleteAgent(agentId: String) {
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { baseUrl ->
            client.delete("$baseUrl/$agentId")
        }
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
        for (baseUrl in candidateGatewayUrls(agentsUrl)) {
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

    /**
     * Emulator builds target the host gateway at 10.0.2.2 (Android emulator networking).
     * JVM unit tests on the dev machine can fall back to 127.0.0.1 when 10.0.2.2 is unreachable.
     *
     * @see <a href="https://developer.android.com/studio/run/emulator-networking">Android Emulator networking</a>
     */
    private fun candidateGatewayUrls(url: String): List<String> =
        if (url.contains("10.0.2.2")) {
            listOf(url, url.replace("10.0.2.2", "127.0.0.1"))
        } else {
            listOf(url)
        }

    suspend fun connectAgent(name: String, endpoint: String, apiKey: String): ConnectedAgentDto {
        var lastError: Throwable? = null
        for (url in candidateGatewayUrls(agentsUrl)) {
            try {
                val response: ConnectAgentResponse = client.post("$url/connect") {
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
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Unable to connect agent.")
    }

    suspend fun sendUiAction(agentId: String, sessionId: String, action: String, payload: Map<String, String>): String {
        var lastError: Throwable? = null
        for (url in candidateGatewayUrls(actionUrl)) {
            try {
                val response = client.post(url) {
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
                }.bodyAsText()
                return runCatching {
                    json.parseToJsonElement(response)
                        .jsonObject["text"]
                        ?.jsonPrimitive
                        ?.contentOrNull
                }.getOrNull() ?: response
            } catch (error: Throwable) {
                lastError = error
                Log.w("StreamProcessor", "Network error sending UI action to $url: ${error.message}")
            }
        }
        throw lastError ?: IllegalStateException("Unable to send UI action.")
    }

    suspend fun listAuditEvents(limit: Int = 50): List<AuditEventDto> {
        val boundedLimit = limit.coerceIn(1, 250)
        var lastError: Throwable? = null
        val baseUrls = candidateGatewayUrls(agentsUrl)
            .map { it.removeSuffix("/api/agents").trimEnd('/') }
            .distinct()
        for (baseUrl in baseUrls) {
            try {
                return client.get("$baseUrl/api/audit/events?limit=$boundedLimit")
                    .body<AuditEventListResponse>()
                    .events
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Unable to load audit events.")
    }

    suspend fun createPairingToken(
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto {
        var lastError: Throwable? = null
        for (baseUrl in candidateGatewayUrls(vaultBaseUrl)) {
            try {
                val response = client.post("$baseUrl/pairing-tokens") {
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
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Unable to create pairing token.")
    }

    suspend fun listPairingTokens(): List<VaultPairingTokenDto> =
        retryGatewayUrls({ candidateGatewayUrls(vaultBaseUrl) }) { baseUrl ->
            client.get("$baseUrl/pairing-tokens").body<VaultPairingTokenListResponse>().tokens
        }

    suspend fun revokePairingToken(tokenId: String) {
        retryGatewayUrls({ candidateGatewayUrls(vaultBaseUrl) }) { baseUrl ->
            client.post("$baseUrl/revoke") {
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("tokenId", tokenId)
                })
            }
        }
    }

    suspend fun updatePairingToken(
        tokenId: String,
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto {
        var lastError: Throwable? = null
        for (baseUrl in candidateGatewayUrls(vaultBaseUrl)) {
            try {
                val response = client.patch("$baseUrl/pairing-tokens/$tokenId") {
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
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Unable to update pairing token.")
    }

    suspend fun regeneratePairingToken(tokenId: String): VaultPairingTokenDto {
        var lastError: Throwable? = null
        for (baseUrl in candidateGatewayUrls(vaultBaseUrl)) {
            try {
                val response = client.post("$baseUrl/pairing-tokens/$tokenId/regenerate")
                return response.body<JsonObject>().jsonObject["token"]?.let {
                    json.decodeFromJsonElement(VaultPairingTokenDto.serializer(), it)
                } ?: error("Pairing token regenerate response did not include token.")
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Unable to regenerate pairing token.")
    }

    /**
     * Generic retry helper that iterates candidate gateway URLs, returning the first
     * successful result or throwing the last error. CancellationException is always rethrown.
     */
    private suspend fun <T> retryGatewayUrls(
        urlProvider: () -> List<String>,
        block: suspend (String) -> T
    ): T {
        var lastError: Throwable? = null
        for (url in urlProvider()) {
            try {
                return block(url)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("All gateway URLs failed.")
    }

    companion object {
        private const val DEFAULT_GATEWAY_BASE_URL = "http://10.0.2.2:3000"
        private const val DEFAULT_GATEWAY_STREAM_URL = "$DEFAULT_GATEWAY_BASE_URL/api/chat/stream"
        private const val DEFAULT_GATEWAY_CHAT_REQUESTS_URL = "$DEFAULT_GATEWAY_BASE_URL/api/chat/requests"
        private const val DEFAULT_GATEWAY_ACTION_URL = "$DEFAULT_GATEWAY_BASE_URL/api/chat/action"
        private const val DEFAULT_GATEWAY_AGENTS_URL = "$DEFAULT_GATEWAY_BASE_URL/api/agents"
        private const val DEFAULT_GATEWAY_VAULT_URL = "$DEFAULT_GATEWAY_BASE_URL/api/vault"

        fun gatewayEndpoints(baseUrl: String): GatewayEndpoints {
            val normalizedBase = baseUrl.trim().trimEnd('/')
            return GatewayEndpoints(
                streamUrl = "$normalizedBase/api/chat/stream",
                chatRequestsUrl = "$normalizedBase/api/chat/requests",
                actionUrl = "$normalizedBase/api/chat/action",
                agentsUrl = "$normalizedBase/api/agents",
                vaultBaseUrl = "$normalizedBase/api/vault"
            )
        }
    }

    data class GatewayEndpoints(
        val streamUrl: String,
        val chatRequestsUrl: String,
        val actionUrl: String,
        val agentsUrl: String,
        val vaultBaseUrl: String
    )
}

internal class GatewaySseStreamSource(
    private val client: HttpClient,
    private val json: Json,
    private val url: String,
    private val agentId: String,
    private val sessionId: String,
    private val requestId: String = "",
    private val fallback: MockStreamSource,
    private val strict: Boolean
) : StreamSource {
    override fun stream(prompt: String): Flow<AgentFrame> {
        val gatewayFlow = flow {
            client.sse(
                urlString = url,
                request = {
                    gatewayStreamParameters(prompt, agentId, sessionId, requestId).forEach { (key, value) ->
                        parameter(key, value)
                    }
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
                Log.w("StreamProcessor", "Gateway stream unavailable; using local mock stream: ${error.message}")
                emitAll(fallback.stream(prompt))
            }
        }
    }
}

internal fun gatewayStreamParameters(
    prompt: String,
    agentId: String,
    sessionId: String,
    requestId: String
): Map<String, String> =
    if (requestId.isNotBlank()) {
        mapOf("requestId" to requestId)
    } else {
        mapOf(
            "agentId" to agentId,
            "sessionId" to sessionId,
            "prompt" to prompt
        )
    }
