package com.universal.messenger.diagnostics

import com.universal.messenger.db.AgentEntity
import com.universal.messenger.viewmodel.ChatMessage
import com.universal.messenger.viewmodel.ChatUiState
import java.net.URI
import java.time.Instant

fun buildDiagnosticsReport(
    uiState: ChatUiState,
    appVersion: String,
    versionCode: Int,
    packageName: String,
    sdkInt: Int,
    generatedAt: String = Instant.now().toString()
): String {
    val messageCounts = uiState.messages.groupingBy { message ->
        when (message) {
            is ChatMessage.User -> "user"
            is ChatMessage.Command -> "command"
            is ChatMessage.AgentText -> "agent"
            is ChatMessage.GenerativeUiCard -> "card"
        }
    }.eachCount()
    return buildString {
        appendLine("Awwal diagnostics")
        appendLine("generatedAt=$generatedAt")
        appendLine("appVersion=$appVersion ($versionCode)")
        appendLine("package=$packageName")
        appendLine("androidSdk=$sdkInt")
        appendLine()
        appendLine("Gateway")
        appendLine("baseUrl=${redactUrl(uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl })}")
        appendLine("status=${uiState.gatewayConnectionStatus}")
        appendLine("keyConfigured=${uiState.gatewayApiKey.isNotBlank()}")
        appendLine("mockFallback=${uiState.usesMockStreamFallback}")
        appendLine("setupHermesReady=${uiState.setupHermesReady}")
        appendLine("onboardingCompleted=${uiState.onboardingCompleted}")
        appendLine()
        appendLine("Agents")
        appendLine("count=${uiState.availableAgents.size}")
        uiState.availableAgents.forEach { agent -> appendLine(agent.diagnosticsLine()) }
        appendLine()
        appendLine("Chat")
        appendLine("activeAgent=${uiState.activeAgentId}")
        appendLine("activeSession=${uiState.activeSessionId}")
        appendLine("sessions=${uiState.availableSessions.size}")
        appendLine("inboxRows=${uiState.inboxSummaries.size}")
        appendLine("messages=${uiState.messages.size} $messageCounts")
        appendLine("streamingState=${uiState.streamingState::class.simpleName}")
        appendLine("loading=${uiState.isLoading}")
        appendLine()
        appendLine("Vault")
        appendLine("unlocked=${uiState.vaultUnlocked}")
        appendLine("pairingTokensLoaded=${uiState.vaultPairingTokens.size}")
        appendLine("generatedTokenPresent=${uiState.lastGeneratedPairingToken != null}")
        appendLine()
        appendLine("Last error")
        appendLine(redactSensitive(uiState.error ?: "none"))
    }
}

internal fun redactSensitive(value: String): String = value
    .replace(Regex("Bearer\\s+[A-Za-z0-9._~+/=-]+", RegexOption.IGNORE_CASE), "Bearer [redacted]")
    .replace(Regex("(api[_-]?key|access[_-]?key|token|secret|authorization)=([^\\s&]+)", RegexOption.IGNORE_CASE), "$1=[redacted]")
    .replace(Regex("um_[A-Za-z0-9_-]+"), "um_[redacted]")

private fun AgentEntity.diagnosticsLine(): String = buildString {
    append("- id=$agentId")
    append(" name=${redactSensitive(name)}")
    append(" type=$agentType")
    append(" status=$status")
    append(" endpoint=${redactUrl(endpoint)}")
    append(" capabilities=${capabilities.ifBlank { "none" }}")
    append(" validatedAt=$validatedAt")
}

private fun redactUrl(value: String): String {
    if (value.isBlank()) return "none"
    return runCatching {
        val uri = URI(value)
        val scheme = uri.scheme ?: "https"
        val host = uri.host ?: value.removePrefix("$scheme://").substringBefore('/').substringBefore('?')
        val port = if (uri.port > 0) ":${uri.port}" else ""
        "$scheme://$host$port"
    }.getOrDefault("[redacted-url]")
}
