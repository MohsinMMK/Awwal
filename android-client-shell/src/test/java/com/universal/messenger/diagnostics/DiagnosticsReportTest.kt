package com.universal.messenger.diagnostics

import com.universal.messenger.db.AgentEntity
import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsReportTest {
    @Test
    fun reportRedactsSecretsAndUrlPaths() {
        val report = buildDiagnosticsReport(
            uiState = ChatUiState(
                gatewayBaseUrl = "https://awwal.example.com/setup?code=secret-code&apiKey=abc",
                gatewayApiKey = "super-secret-key",
                gatewayConnectionStatus = GatewayConnectionStatus.Online,
                availableAgents = listOf(
                    AgentEntity(
                        gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                        agentId = "hermes",
                        name = "Hermes",
                        avatarUrl = "",
                        description = "Agent",
                        endpoint = "https://agent.example.com/agents/hermes?token=abc",
                        capabilities = "chat,tools"
                    )
                ),
                error = "Authorization=Bearer abc123 token=um_secret apiKey=plain"
            ),
            appVersion = "1.2.3",
            versionCode = 7,
            packageName = "com.example",
            sdkInt = 35,
            generatedAt = "2026-01-01T00:00:00Z"
        )

        assertTrue(report.contains("keyConfigured=true"))
        assertTrue(report.contains("https://awwal.example.com"))
        assertTrue(report.contains("https://agent.example.com"))
        assertFalse(report.contains("super-secret-key"))
        assertFalse(report.contains("secret-code"))
        assertFalse(report.contains("abc123"))
        assertFalse(report.contains("um_secret"))
        assertFalse(report.contains("apiKey=plain"))
    }

    @Test
    fun redactSensitiveCoversCommonSecretShapes() {
        val redacted = redactSensitive("Bearer abc token=def access_key=ghi secret=jkl um_token")

        assertFalse(redacted.contains("abc"))
        assertFalse(redacted.contains("def"))
        assertFalse(redacted.contains("ghi"))
        assertFalse(redacted.contains("jkl"))
        assertFalse(redacted.contains("um_token"))
    }
}
