package com.universal.messenger.network
import android.util.Log

import com.universal.messenger.model.AgentFrame
import com.universal.messenger.model.AgentRuntimeCapabilities
import com.universal.messenger.model.FrameType
import io.ktor.client.*
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.call.body
import io.ktor.client.plugins.sse.*
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.sse.ServerSentEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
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
    val runtimeCapabilities: AgentRuntimeCapabilities = AgentRuntimeCapabilities(),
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
    val category: String = "General",
    val aliases: List<String> = emptyList(),
    val args: List<AgentCommandArgDto> = emptyList(),
    val scope: List<String> = emptyList(),
    val surface: String = "execute",
    val risk: String = "normal"
)

@Serializable
data class AgentCommandListResponse(
    val agentId: String,
    val commands: List<AgentCommandDto> = emptyList()
)

@Serializable
data class AgentCapabilitiesResponse(
    val agentId: String,
    val capabilities: List<String> = emptyList(),
    val runtimeCapabilities: AgentRuntimeCapabilities = AgentRuntimeCapabilities(),
    val status: String = "connected",
    val type: String = "hermes"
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
    val prompt: String? = null,
    val type: String = "output",
    val message: String? = null,
    val session: HermesSessionDto? = null
)

/** T3-F2: `POST /api/agents/hermes/sessions/:sessionId/rewind` request (gateway contract, one turn only). */
@Serializable
data class HermesRewindRequest(
    // No default value: kotlinx.serialization omits defaults, and the contract requires `turns` on the wire.
    val turns: Int,
    val expectedLastUserMessageId: String,
    val clientRequestId: String
)

/** T3-F2: rewind result; errors carry `success:false`, a user-safe `error` and a machine `code`. */
@Serializable
data class HermesRewindResponse(
    val success: Boolean,
    val sessionId: String = "",
    val rewoundTurns: Int = 0,
    val prefill: String = "",
    val notice: String = "",
    val error: String? = null,
    val code: String? = null
)

/** T3-F2: rewind failures mapped from the gateway `code` (or HTTP status when the body is unreadable). */
sealed class HermesRewindException(message: String) : Exception(message) {
    /** 409 SESSION_BUSY: a run is still active for the session. */
    class Busy(m: String) : HermesRewindException(m)
    /** 409 TRANSCRIPT_DIVERGED: the last user message is no longer the one the phone saw. */
    class Diverged(m: String) : HermesRewindException(m)
    /** 409 NOTHING_TO_UNDO: Hermes has no user turn to rewind. */
    class NothingToUndo(m: String) : HermesRewindException(m)
    /** 501 REWIND_UNSUPPORTED: the agent bridge cannot rewind (OpenClaw, mock). */
    class Unsupported(m: String) : HermesRewindException(m)
    /** 400/404/502/503/transport: nothing is known to have changed. */
    class Unavailable(m: String) : HermesRewindException(m)
}

@Serializable
data class HermesSessionDto(
    val agentId: String = "hermes",
    val sessionId: String,
    val title: String = "",
    val summary: String = "",
    val status: String = "active",
    val source: String = "awwal",
    val parentSessionId: String? = null,
    val messageCount: Int = 0,
    val createdAt: JsonElement? = null,
    val lastActivityAt: JsonElement? = null,
    val isRemote: Boolean = true,
    val canDelete: Boolean = false
)

@Serializable
data class HermesSessionListResponse(val sessions: List<HermesSessionDto> = emptyList())

@Serializable
data class HermesSessionResponse(val session: HermesSessionDto)

@Serializable
data class CreateHermesSessionRequest(val title: String? = null)

@Serializable
data class HermesSessionMessageDto(
    val id: String,
    val role: String,
    val text: String,
    val createdAt: JsonElement? = null
)

@Serializable
data class HermesSessionMessagesResponse(
    val sessionId: String,
    val messages: List<HermesSessionMessageDto> = emptyList(),
    val nextOffset: Int? = null,
    val hasMore: Boolean = false
)

@Serializable
data class CommandCompletionItemDto(
    val text: String,
    val display: String = text,
    val description: String = ""
)

@Serializable
data class CommandCompletionResponse(
    val items: List<CommandCompletionItemDto> = emptyList(),
    val replaceFrom: Int = 0
)

data class UiActionResult(
    val text: String = "",
    val updatedUi: JsonObject? = null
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
    val gatewayApiKey: String = "",
    val gatewayId: String = "",
    val deviceId: String = "",
    val deviceToken: String = "",
    val scopes: List<String> = emptyList(),
    val agentId: String = "hermes",
    val connectHermes: Boolean = true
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

@Serializable
data class DeviceSummaryDto(
    val deviceId: String,
    val label: String,
    val accountId: String = "",
    val scopes: List<String> = emptyList(),
    val createdAt: Long,
    val lastSeenAt: Long? = null,
    val revokedAt: Long? = null
)

@Serializable
data class DeviceListResponse(val devices: List<DeviceSummaryDto> = emptyList())

@Serializable
data class AgentRunStatusDto(
    val runId: String,
    val status: String,
    val terminal: Boolean = false,
    val output: String? = null,
    val error: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null
)

enum class GatewayProbeResult {
    ONLINE,
    UNAUTHENTICATED,
    OFFLINE
}

class StreamProcessor(
    private val client: HttpClient,
    private val streamClient: HttpClient = client,
    private val json: Json,
    gatewayUrl: String = DEFAULT_GATEWAY_STREAM_URL,
    agentsUrl: String = DEFAULT_GATEWAY_AGENTS_URL,
    actionUrl: String = DEFAULT_GATEWAY_ACTION_URL,
    vaultBaseUrl: String = DEFAULT_GATEWAY_VAULT_URL,
    private val setupClient: HttpClient = GatewayHttpClientFactory.create(json = json),
    private val streamSourceFactory: (
        client: HttpClient,
        json: Json,
        url: String,
        agentId: String,
        sessionId: String
    ) -> StreamSource = DEFAULT_STREAM_SOURCE_FACTORY,
    /** T6-F1 test seam: one SSE connection per call. Default: [KtorSseConnector] on [streamClient]. */
    private val resumableConnectorFactory: (
        (url: String, configure: HttpRequestBuilder.() -> Unit) -> SseConnector
    )? = null
) {
    private var gatewayUrl: String = gatewayUrl
    private var agentsUrl: String = agentsUrl
    private var actionUrl: String = actionUrl
    private var vaultBaseUrl: String = vaultBaseUrl

    fun currentGatewayBaseUrl(): String = agentsUrl.removeSuffix("/api/agents")

    fun updateGatewayBaseUrl(baseUrl: String) {
        val endpoints = gatewayEndpoints(baseUrl)
        gatewayUrl = endpoints.streamUrl
        agentsUrl = endpoints.agentsUrl
        actionUrl = endpoints.actionUrl
        vaultBaseUrl = endpoints.vaultBaseUrl
    }

    suspend fun probeGatewayHealth(): Boolean {
        return probeGatewayStatus() == GatewayProbeResult.ONLINE
    }

    suspend fun probeGatewayStatus(): GatewayProbeResult {
        val baseUrl = currentGatewayBaseUrl().trimEnd('/')
        return try {
            client.get("$baseUrl/api/setup/discover").body<SetupDiscoverResponse>()
            GatewayProbeResult.ONLINE
        } catch (error: Throwable) {
            error.rethrowIfCancellation()
            Log.w("StreamProcessor", "Authenticated gateway probe failed: ${error.message}")
            if (error is ClientRequestException && error.response.status.value in setOf(401, 403)) {
                GatewayProbeResult.UNAUTHENTICATED
            } else {
                GatewayProbeResult.OFFLINE
            }
        }
    }

    suspend fun fetchSetupDiscover(): SetupDiscoverResponse {
        val baseUrl = currentGatewayBaseUrl().trimEnd('/')
        return client.get("$baseUrl/api/setup/discover").body()
    }

    /**
     * T5-F5: `GET /api/system/status` (scope `gateway:read`). Every failure is rethrown as
     * [SystemStatusException]; cancellation is rethrown unchanged. The body is never logged.
     * `Retry-After` uses T6's RFC 9110 parser (delay-seconds and all three HTTP-date forms).
     */
    suspend fun fetchSystemStatus(nowMillis: () -> Long = System::currentTimeMillis): SystemStatusDto {
        val baseUrl = currentGatewayBaseUrl().trimEnd('/')
        val text = try {
            client.get("$baseUrl/api/system/status") {
                header(io.ktor.http.HttpHeaders.Accept, ContentType.Application.Json.toString())
            }.bodyAsText()
        } catch (error: Throwable) {
            error.rethrowIfCancellation()
            throw SystemStatusException(systemStatusFailureOf(error, nowMillis()))
        }
        return try {
            json.decodeFromString<SystemStatusDto>(text)
        } catch (error: IllegalArgumentException) {
            // kotlinx SerializationException extends IllegalArgumentException.
            throw SystemStatusException(SystemStatusFailure.InvalidResponse)
        }
    }

    private fun systemStatusFailureOf(error: Throwable, nowMillis: Long): SystemStatusFailure {
        // No HTTP response: IOException and Ktor's socket/timeout exceptions (and anything else
        // thrown before a response, such as UnresolvedAddressException) mean "no connection".
        val response = (error as? io.ktor.client.plugins.ResponseException)?.response
            ?: return SystemStatusFailure.Offline
        val retryAfterSeconds = RetryAfter.fromResponse(response, nowMillis)?.let { (it + 999) / 1_000 }
        return when (val status = response.status.value) {
            401 -> SystemStatusFailure.Unauthenticated
            403 -> SystemStatusFailure.Forbidden
            404 -> SystemStatusFailure.NotSupported
            429 -> SystemStatusFailure.RateLimited(retryAfterSeconds)
            in 500..599 -> SystemStatusFailure.Unavailable(status, retryAfterSeconds)
            else -> SystemStatusFailure.InvalidResponse
        }
    }

    suspend fun fetchDevices(): List<DeviceSummaryDto> {
        val baseUrl = currentGatewayBaseUrl().trimEnd('/')
        return client.get("$baseUrl/api/devices").body<DeviceListResponse>().devices
    }

    suspend fun revokeDevice(deviceId: String) {
        require(deviceId.matches(Regex("[0-9a-fA-F-]{36}")))
        val baseUrl = currentGatewayBaseUrl().trimEnd('/')
        client.delete("$baseUrl/api/devices/$deviceId")
    }

    suspend fun connectHermesViaGateway(): ConnectedAgentDto {
        val baseUrl = currentGatewayBaseUrl().trimEnd('/')
        val response: SetupConnectHermesResponse = client.post("$baseUrl/api/setup/connect-hermes").body()
        if (!response.success || response.agent == null) {
            throw IllegalStateException(response.error ?: "Unable to connect Hermes.")
        }
        return response.agent
    }

    suspend fun redeemSetupCode(code: String, gatewayBaseHint: String = ""): SetupCodeRedeemResponse {
        val normalizedCode = code.trim().takeIf { it.matches(Regex("[A-Za-z0-9_-]{6,128}")) }
            ?: throw IllegalArgumentException("Setup code has an invalid format.")
        val confirmedBaseUrl = if (gatewayBaseHint.isNotBlank()) {
            GatewayUrlPolicy.normalizeBaseUrl(gatewayBaseHint)
                ?: throw IllegalArgumentException(
                    "Gateway must use HTTPS (or an approved local development host)."
                )
        } else {
            GatewayUrlPolicy.normalizeBaseUrl(currentGatewayBaseUrl())
                ?: throw IllegalStateException("The current gateway URL is invalid.")
        }
        var lastError: Throwable? = null
        for (baseUrl in listOf(confirmedBaseUrl)) {
            if (baseUrl.isBlank()) continue
            try {
                val response: SetupCodeRedeemResponse = try {
                    setupClient.post("$baseUrl/api/setup/local-exchange") {
                        contentType(ContentType.Application.Json)
                        setBody(buildJsonObject {
                            put("code", normalizedCode)
                            put("label", "Recovered Awwal Android")
                        })
                    }.body()
                } catch (localRecoveryError: Throwable) {
                    localRecoveryError.rethrowIfCancellation()
                    setupClient.get("$baseUrl/api/setup/codes/$normalizedCode").body()
                }
                val redeemedBaseUrl = GatewayUrlPolicy.normalizeBaseUrl(response.gatewayUrl)
                    ?: throw IllegalStateException("Setup response contains an invalid gateway URL.")
                if (redeemedBaseUrl != baseUrl) {
                    throw SecurityException("Setup response origin does not match the confirmed gateway.")
                }
                val credential = response.deviceToken.ifBlank { response.gatewayApiKey }
                if (credential.isBlank()) {
                    throw IllegalStateException("Setup response did not include a gateway access key.")
                }
                return response.copy(
                    gatewayUrl = redeemedBaseUrl,
                    gatewayApiKey = credential,
                    deviceToken = response.deviceToken.ifBlank { credential }
                )
            } catch (error: Throwable) {
                error.rethrowIfCancellation()
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("Setup code is invalid or expired.")
    }
    /** Streams agent frames from the selected connected gateway agent. */
    fun streamAgentEvents(prompt: String, agentId: String = "hermes", sessionId: String = "default"): Flow<AgentFrame> {
        return streamSourceFactory(streamClient, json, gatewayUrl, agentId, sessionId).stream(prompt)
    }

    /**
     * T6-F1 resumable stream: frames plus connection lifecycle. Resume (Last-Event-ID) is enabled
     * only when the message carries a `clientRequestId`, so a reconnect can never submit twice.
     * A custom legacy [streamSourceFactory] (tests) is wrapped without resume.
     */
    fun streamAgentEventsResumable(
        prompt: String,
        agentId: String = "hermes",
        sessionId: String = "default",
        clientRequestId: String?,
        connectivity: ConnectivityObserver = ConnectivityObserver.AlwaysOnline
    ): Flow<GatewayStreamEvent> {
        if (resumableConnectorFactory == null && streamSourceFactory !== DEFAULT_STREAM_SOURCE_FACTORY) {
            return streamAgentEvents(prompt, agentId, sessionId).map { GatewayStreamEvent.Frame(it, null) }
        }
        val wireId = ClientRequestIds.forWire(clientRequestId)
        val url = gatewayUrl
        val configure: HttpRequestBuilder.() -> Unit = {
            applyChatStreamRequest(json, agentId, sessionId, prompt, wireId)
        }
        val connector = resumableConnectorFactory?.invoke(url, configure)
            ?: KtorSseConnector(streamClient, url, configure = configure)
        return ResumableGatewayStreamSource(
            connector = connector,
            json = json,
            resumeEnabled = wireId != null,
            connectivity = connectivity
        ).events()
    }

    suspend fun getAgentRunStatus(runId: String, agentId: String = "hermes"): AgentRunStatusDto {
        require(runId.matches(Regex("[A-Za-z0-9][A-Za-z0-9._:-]{0,127}")))
        val baseUrl = currentGatewayBaseUrl().trimEnd('/')
        return client.get("$baseUrl/api/chat/runs/$runId") {
            parameter("agentId", agentId)
        }.body()
    }

    suspend fun listConnectedAgents(): List<ConnectedAgentDto> =
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { url ->
            client.get(url).body<AgentListResponse>().agents
        }

    suspend fun getAgentCapabilities(agentId: String): AgentCapabilitiesResponse =
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { baseUrl ->
            client.get("$baseUrl/$agentId/capabilities").body()
        }

    suspend fun listAgentCommands(agentId: String): List<AgentCommandDto> =
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { baseUrl ->
            client.get("$baseUrl/$agentId/commands").body<AgentCommandListResponse>().commands
        }

    suspend fun listHermesSessions(): List<HermesSessionDto> =
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { baseUrl ->
            client.get("$baseUrl/hermes/sessions").body<HermesSessionListResponse>().sessions
        }

    suspend fun createHermesSession(title: String? = null): HermesSessionDto =
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { baseUrl ->
            client.post("$baseUrl/hermes/sessions") {
                contentType(ContentType.Application.Json)
                setBody(CreateHermesSessionRequest(title?.trim()?.takeIf { it.isNotEmpty() }))
            }.body<HermesSessionResponse>().session
        }

    suspend fun activateHermesSession(sessionId: String): HermesSessionDto =
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { baseUrl ->
            client.post("$baseUrl/hermes/sessions/${sessionId.encodeURLPathPart()}/activate")
                .body<HermesSessionResponse>().session
        }

    /**
     * T3-F2: rewinds the last user turn of a native Hermes session (Hermes `/undo`, disk-consistent).
     * Retrying another candidate URL is safe because the gateway deduplicates by [clientRequestId];
     * HTTP error responses are mapped, not retried.
     */
    suspend fun rewindHermesSession(
        sessionId: String,
        expectedLastUserMessageId: String,
        clientRequestId: String
    ): HermesRewindResponse {
        val outcome = try {
            retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { baseUrl ->
                val response = try {
                    client.post("$baseUrl/hermes/sessions/${sessionId.encodeURLPathPart()}/rewind") {
                        contentType(ContentType.Application.Json)
                        setBody(
                            HermesRewindRequest(
                                turns = 1,
                                expectedLastUserMessageId = expectedLastUserMessageId,
                                clientRequestId = clientRequestId
                            )
                        )
                    }
                } catch (error: io.ktor.client.plugins.ResponseException) {
                    error.response
                }
                val parsed = runCatching { response.body<HermesRewindResponse>() }.getOrNull()
                if (response.status.value in 200..299 && parsed?.success == true) {
                    Result.success(parsed)
                } else {
                    Result.failure(rewindFailure(response.status.value, parsed))
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            throw HermesRewindException.Unavailable(error.message ?: "Gateway unavailable")
        }
        return outcome.getOrThrow()
    }

    private fun rewindFailure(status: Int, body: HermesRewindResponse?): HermesRewindException {
        val message = body?.error?.takeIf { it.isNotBlank() } ?: "Rewind failed with HTTP $status"
        return when (body?.code) {
            "SESSION_BUSY" -> HermesRewindException.Busy(message)
            "TRANSCRIPT_DIVERGED" -> HermesRewindException.Diverged(message)
            "NOTHING_TO_UNDO" -> HermesRewindException.NothingToUndo(message)
            "REWIND_UNSUPPORTED" -> HermesRewindException.Unsupported(message)
            null -> if (status == 501) {
                HermesRewindException.Unsupported(message)
            } else {
                HermesRewindException.Unavailable(message)
            }
            else -> HermesRewindException.Unavailable(message)
        }
    }

    suspend fun getHermesSessionMessages(
        sessionId: String,
        offset: Int = 0,
        limit: Int = 200
    ): HermesSessionMessagesResponse =
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { baseUrl ->
            client.get("$baseUrl/hermes/sessions/${sessionId.encodeURLPathPart()}/messages") {
                parameter("offset", offset.coerceAtLeast(0))
                parameter("limit", limit.coerceIn(1, 200))
            }.body()
        }

    suspend fun completeAgentCommand(
        agentId: String,
        sessionId: String,
        text: String
    ): CommandCompletionResponse =
        retryGatewayUrls({ candidateGatewayUrls(agentsUrl) }) { baseUrl ->
            client.get("$baseUrl/$agentId/commands/complete") {
                parameter("sessionId", sessionId)
                parameter("text", text.take(12_000))
            }.body()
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
    ): SlashCommandResponse {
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
                error.rethrowIfCancellation()
                lastError = error
            }
        }
        response ?: throw lastError ?: IllegalStateException("Slash command failed.")
        if (!response.success) {
            throw IllegalStateException(response.error ?: "Slash command failed.")
        }
        return response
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

    suspend fun sendUiAction(agentId: String, sessionId: String, action: String, payload: Map<String, String>): UiActionResult {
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
                return parseUiActionResult(response)
            } catch (error: Throwable) {
                error.rethrowIfCancellation()
                lastError = error
                Log.w("StreamProcessor", "Network error sending UI action to $url: ${error.message}")
            }
        }
        throw lastError ?: IllegalStateException("Unable to send UI action.")
    }

    private fun parseUiActionResult(response: String): UiActionResult = runCatching {
        val body = json.parseToJsonElement(response).jsonObject
        UiActionResult(
            text = body["text"]?.jsonPrimitive?.contentOrNull
                ?: body["error"]?.jsonPrimitive?.contentOrNull
                ?: "",
            updatedUi = body["updatedUi"] as? JsonObject
        )
    }.getOrElse {
        UiActionResult(text = response)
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
                error.rethrowIfCancellation()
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
                error.rethrowIfCancellation()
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
                error.rethrowIfCancellation()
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
                error.rethrowIfCancellation()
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
        private val DEFAULT_STREAM_SOURCE_FACTORY: (HttpClient, Json, String, String, String) -> StreamSource =
            { streamClient, streamJson, streamUrl, streamAgentId, streamSessionId ->
                GatewaySseStreamSource(
                    client = streamClient,
                    json = streamJson,
                    url = streamUrl,
                    agentId = streamAgentId,
                    sessionId = streamSessionId
                )
            }
        private const val DEFAULT_GATEWAY_BASE_URL = "http://10.0.2.2:3000"
        private const val DEFAULT_GATEWAY_STREAM_URL = "$DEFAULT_GATEWAY_BASE_URL/api/chat/stream"
        private const val DEFAULT_GATEWAY_ACTION_URL = "$DEFAULT_GATEWAY_BASE_URL/api/chat/action"
        private const val DEFAULT_GATEWAY_AGENTS_URL = "$DEFAULT_GATEWAY_BASE_URL/api/agents"
        private const val DEFAULT_GATEWAY_VAULT_URL = "$DEFAULT_GATEWAY_BASE_URL/api/vault"

        fun gatewayEndpoints(baseUrl: String): GatewayEndpoints {
            val normalizedBase = baseUrl.trim().trimEnd('/')
            return GatewayEndpoints(
                streamUrl = "$normalizedBase/api/chat/stream",
                actionUrl = "$normalizedBase/api/chat/action",
                agentsUrl = "$normalizedBase/api/agents",
                vaultBaseUrl = "$normalizedBase/api/vault"
            )
        }
    }

    data class GatewayEndpoints(
        val streamUrl: String,
        val actionUrl: String,
        val agentsUrl: String,
        val vaultBaseUrl: String
    )
}

private fun Throwable.rethrowIfCancellation() {
    if (this is CancellationException) throw this
}

internal fun decodeAgentFrameEvent(json: Json, eventName: String?, eventData: String?): AgentFrame? {
    val data = eventData?.takeIf { it.isNotBlank() && it != "[DONE]" } ?: return null
    return runCatching { json.decodeFromString<AgentFrame>(data) }
        .getOrElse {
            val eventType = eventName?.takeIf { it.isNotBlank() } ?: return null
            val frameType = runCatching { FrameType.valueOf(eventType) }.getOrNull() ?: return null
            val payload = runCatching { json.parseToJsonElement(data).jsonObject }.getOrNull() ?: return null
            AgentFrame(
                type = frameType,
                timestamp = "",
                payload = payload
            )
        }
}

private fun ServerSentEvent.toAgentFrame(json: Json): AgentFrame? = decodeAgentFrameEvent(json, event, data)

/**
 * POST keeps the prompt out of the URL: query strings are logged by proxies and are capped by
 * Node's ~16 KB request-header limit, which long prompts would exceed.
 */
internal fun HttpRequestBuilder.applyChatStreamRequest(
    json: Json,
    agentId: String,
    sessionId: String,
    prompt: String,
    clientRequestId: String? = null
) {
    method = HttpMethod.Post
    setBody(
        TextContent(
            text = json.encodeToString(
                JsonObject.serializer(),
                buildJsonObject {
                    put("agentId", agentId)
                    put("sessionId", sessionId)
                    put("prompt", prompt)
                    // T1 idempotency key; the resume body is byte-identical to the first one.
                    clientRequestId?.let { put("clientRequestId", it) }
                }
            ),
            contentType = ContentType.Application.Json
        )
    )
}

internal class GatewaySseStreamSource(
    private val client: HttpClient,
    private val json: Json,
    private val url: String,
    private val agentId: String,
    private val sessionId: String
) : StreamSource {
    override fun stream(prompt: String): Flow<AgentFrame> {
        return flow {
            client.sse(
                urlString = url,
                request = { applyChatStreamRequest(json, agentId, sessionId, prompt) }
            ) {
                incoming.collect { sseEvent: ServerSentEvent ->
                    val frame = sseEvent.toAgentFrame(json)
                    if (frame != null) {
                        emit(frame)
                    }
                }
            }
        }
    }
}
