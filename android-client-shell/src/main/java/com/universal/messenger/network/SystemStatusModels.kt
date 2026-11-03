package com.universal.messenger.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/*
 * T5-F5: client DTOs for T1's frozen `GET /api/system/status` contract (T1 spec §5.2).
 * Every field has a default so older/newer gateways decode (the app Json ignores unknown keys).
 * Fields intentionally not displayed: gateway.gatewayId, gateway.packageVersion, gateway.startedAt,
 * bridges[].basePath, agents[].capabilities beyond the count. The payload is never logged,
 * persisted, exported or shared.
 */

@Serializable
data class SystemStatusDto(
    val status: String = "unknown",
    val checkedAt: String = "",
    val gateway: SystemGatewayDto = SystemGatewayDto(),
    val store: SystemStoreDto = SystemStoreDto(),
    val bridges: List<SystemBridgeDto> = emptyList(),
    val agents: List<SystemAgentDto> = emptyList(),
    val streams: SystemStreamsDto = SystemStreamsDto(),
    val webhooks: SystemWebhooksDto = SystemWebhooksDto(),
    val plugins: List<SystemPluginDto> = emptyList(),
    val rateLimits: List<SystemRateLimitDto> = emptyList(),
    val devices: SystemDevicesDto = SystemDevicesDto()
)

@Serializable
data class SystemGatewayDto(
    val gatewayId: String = "",
    val version: String = "",
    val packageVersion: String = "",
    val apiVersion: String = "",
    val nodeVersion: String = "",
    val environment: String = "",
    val startedAt: String = "",
    val uptimeSeconds: Long = 0,
    val draining: Boolean = false,
    /** T1 promises "" when unset; nullable for tolerance. */
    val publicBaseUrl: String? = null
)

@Serializable
data class SystemStoreDto(
    val kind: String = "",
    val healthy: Boolean = false,
    val latencyMs: Long? = null
)

@Serializable
data class SystemBridgeDto(
    val id: String = "",
    val type: String = "",
    val enabled: Boolean = false,
    val basePath: String = "",
    val transport: String = "",
    val healthy: Boolean? = null,
    val latencyMs: Long? = null,
    val checkedAt: String? = null,
    val cached: Boolean = false,
    val errorCode: String? = null
)

@Serializable
data class SystemAgentDto(
    val agentId: String = "",
    val name: String = "",
    val type: String = "",
    val status: String = "",
    val source: String = "",
    val capabilities: List<String> = emptyList()
)

@Serializable
data class SystemStreamLimitsDto(
    val retryMs: Long = 0,
    val maxFramesPerStream: Long = 0,
    val maxBytesPerStream: Long = 0,
    val totalBytes: Long = 0,
    val retentionSeconds: Long = 0,
    val detachGraceSeconds: Long = 0
)

@Serializable
data class SystemStreamsDto(
    val active: Int = 0,
    val detached: Int = 0,
    val retained: Int = 0,
    val bufferedBytes: Long = 0,
    val limits: SystemStreamLimitsDto = SystemStreamLimitsDto()
)

@Serializable
data class SystemWebhooksDto(
    val enabled: Boolean = false,
    val endpoints: Int = 0,
    val enabledEndpoints: Int = 0,
    val pendingDeliveries: Int = 0,
    val failedDeliveries24h: Int = 0,
    val lastDeliveryAt: String? = null
)

@Serializable
data class SystemPluginStatsDto(
    val invocations: Long = 0,
    val errors: Long = 0,
    val lastErrorAt: String? = null
)

@Serializable
data class SystemPluginDto(
    val name: String = "",
    val version: String = "",
    val hooks: List<String> = emptyList(),
    val status: String = "",
    val stats: SystemPluginStatsDto = SystemPluginStatsDto(),
    /** T1 sends `null` when a plugin's status() throws; the app Json has no coerceInputValues. */
    val metrics: JsonObject? = null
)

@Serializable
data class SystemRateLimitDto(
    val name: String = "",
    val limit: Int = 0,
    val windowSeconds: Long = 0,
    val partition: String = ""
)

@Serializable
data class SystemDevicesDto(val active: Int = 0)

/** T5-F5: typed failure of `GET /api/system/status`. */
sealed interface SystemStatusFailure {
    /** 404: the gateway predates T1-F5. */
    data object NotSupported : SystemStatusFailure
    /** 401. */
    data object Unauthenticated : SystemStatusFailure
    /** 403: the credential lacks `gateway:read`. */
    data object Forbidden : SystemStatusFailure
    /** 429. */
    data class RateLimited(val retryAfterSeconds: Long?) : SystemStatusFailure
    /** 5xx. */
    data class Unavailable(val httpStatus: Int, val retryAfterSeconds: Long?) : SystemStatusFailure
    /** No HTTP response (IOException). */
    data object Offline : SystemStatusFailure
    /** Body did not decode, or another 4xx. */
    data object InvalidResponse : SystemStatusFailure
}

class SystemStatusException(val failure: SystemStatusFailure) : Exception()
