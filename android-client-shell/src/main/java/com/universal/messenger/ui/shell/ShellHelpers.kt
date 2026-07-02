package com.universal.messenger.ui.shell

import com.universal.messenger.BuildConfig
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.VaultPairingTokenUi
import java.text.DateFormat
import java.util.Date

internal fun isLocalGateway(gatewayUrl: String = BuildConfig.AWWAL_GATEWAY_URL): Boolean {
    val normalized = gatewayUrl.trim().lowercase()
    return normalized.contains("10.0.2.2")
        || normalized.contains("localhost")
        || normalized.contains("127.0.0.1")
}

internal fun defaultAgentEndpoint(
    agentType: String,
    gatewayUrl: String = BuildConfig.AWWAL_GATEWAY_URL
): String {
    val base = gatewayUrl.trim().trimEnd('/')
    return if (isLocalGateway(base)) {
        "$base/api/mock-agents/$agentType"
    } else {
        "$base/agents/$agentType"
    }
}

internal fun defaultAgentApiKey(agentType: String): String {
    return if (isLocalGateway()) "dev-$agentType-key" else ""
}

internal fun effectiveGatewayBaseUrl(uiState: ChatUiState): String =
    uiState.gatewayBaseUrl.ifBlank { BuildConfig.AWWAL_GATEWAY_URL }

internal fun buildClaimCommand(
    token: VaultPairingTokenUi,
    gatewayUrl: String = BuildConfig.AWWAL_GATEWAY_URL
): String {
    val endpoint = defaultAgentEndpoint(token.agentType, gatewayUrl)
    return "node scripts/claim-agent.js connection.json # endpoint=$endpoint"
}

internal fun buildAwwalConnectionJson(
    token: VaultPairingTokenUi,
    gatewayUrl: String = BuildConfig.AWWAL_GATEWAY_URL
): String {
    val normalizedGatewayUrl = gatewayUrl.trim().trimEnd('/')
    val capabilitiesJson = token.capabilities.joinToString(",") { "\"${escapeJsonValue(it)}\"" }
    return """
        {
          "tokenId": "${escapeJsonValue(token.tokenId)}",
          "secret": "${escapeJsonValue(token.token)}",
          "gatewayUrl": "${escapeJsonValue(normalizedGatewayUrl)}",
          "agentType": "${escapeJsonValue(token.agentType)}",
          "capabilities": [$capabilitiesJson]
        }
    """.trimIndent()
}

internal fun escapeJsonValue(value: String): String = value
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

internal fun formatInboxTime(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    return when {
        diff < 60_000 -> "now"
        diff < 60 * 60_000 -> "${diff / 60_000}m"
        diff < 24 * 60 * 60_000 -> "${diff / (60 * 60_000)}h"
        else -> DateFormat.getDateInstance(DateFormat.SHORT).format(Date(timestamp))
    }
}

internal fun formatAgentCheckedAt(value: Long): String =
    if (value <= 0L) "never" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(value))
