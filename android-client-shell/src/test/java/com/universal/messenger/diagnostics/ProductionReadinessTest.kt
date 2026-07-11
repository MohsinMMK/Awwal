package com.universal.messenger.diagnostics

import com.universal.messenger.db.AgentEntity
import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.network.SetupDiscoverHermesDto
import com.universal.messenger.network.SetupDiscoverResponse
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductionReadinessTest {
    @Test
    fun reportContainsTwentySevenFeatures() {
        val report = buildProductionReadinessReport(ChatUiState(), usesMockStreamFallback = false)
        assertEquals(27, report.items.size)
    }

    @Test
    fun fullyConfiguredStackMarksCoreItemsReady() {
        val report = buildProductionReadinessReport(
            uiState = ChatUiState(
                gatewayBaseUrl = "https://awwal.khanect.com",
                gatewayApiKey = "gateway-key",
                gatewayConnectionStatus = GatewayConnectionStatus.Online,
                onboardingCompleted = true,
                setupDiscover = SetupDiscoverResponse(
                    gatewayUrl = "https://awwal.khanect.com",
                    hermes = SetupDiscoverHermesDto(
                        bridgeEnabled = true,
                        bridgeReady = true,
                        upstreamHealthy = true,
                        registered = true
                    )
                ),
                availableAgents = listOf(
                    AgentEntity(
                        gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
                        agentId = "hermes",
                        name = "Hermes",
                        avatarUrl = "",
                        description = "Agent",
                        endpoint = "https://awwal.khanect.com/agents/hermes",
                        capabilities = "chat"
                    )
                )
            ),
            usesMockStreamFallback = false
        )

        val readyIds = report.items
            .filter { it.status == ReadinessStatus.Ready }
            .map { it.id }
            .toSet()

        assertTrue(readyIds.contains("gateway-reachable"))
        assertTrue(readyIds.contains("gateway-credentials"))
        assertTrue(readyIds.contains("hermes-bridge"))
        assertTrue(readyIds.contains("hermes-upstream"))
        assertTrue(readyIds.contains("hermes-registered"))
        assertTrue(readyIds.contains("mobile-onboarding"))
    }

    @Test
    fun freeOnlyProfileSkipsPaidIntegrations() {
        val report = buildProductionReadinessReport(ChatUiState(), usesMockStreamFallback = false)
        val skipped = report.items.filter { it.status == ReadinessStatus.SkippedFree }.map { it.id }.toSet()

        assertEquals(4, report.skippedCount)
        assertTrue(skipped.contains("fcm-push"))
        assertTrue(skipped.contains("crashlytics"))
        assertTrue(skipped.contains("play-store"))
        assertTrue(skipped.contains("paid-postgres"))
    }

    @Test
    fun offlineGatewayMarksReachabilityNeedsSetup() {
        val report = buildProductionReadinessReport(
            uiState = ChatUiState(
                gatewayConnectionStatus = GatewayConnectionStatus.Offline
            ),
            usesMockStreamFallback = false
        )

        val gateway = report.items.first { it.id == "gateway-reachable" }
        assertEquals(ReadinessStatus.NeedsSetup, gateway.status)
    }

    @Test
    fun devMockFallbackMarksStrictStreamingInProgress() {
        val report = buildProductionReadinessReport(
            uiState = ChatUiState(),
            usesMockStreamFallback = true
        )

        val streaming = report.items.first { it.id == "strict-streaming" }
        assertEquals(ReadinessStatus.InProgress, streaming.status)
    }
}
