package com.universal.messenger.ui.settings

import com.universal.messenger.R
import com.universal.messenger.network.SystemBridgeDto
import com.universal.messenger.network.SystemStatusFailure
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T5-F5: pure system status presentation. */
class SystemStatusPresentationTest {
    @Test
    fun overallStatusMapping() {
        assertEquals(StatusLevel.Ok, overallStatusOf("ok"))
        assertEquals(StatusLevel.Degraded, overallStatusOf("Degraded"))
        assertEquals(StatusLevel.Down, overallStatusOf("down"))
        assertEquals(StatusLevel.Unknown, overallStatusOf("maintenance"))
        assertEquals(StatusLevel.Unknown, overallStatusOf(""))
    }

    @Test
    fun formatUptimeCases() {
        assertEquals("Just started", formatUptime(0))
        assertEquals("48 s", formatUptime(48))
        assertEquals("1 h 2 m", formatUptime(3_720))
        assertEquals("1 d 4 h", formatUptime(86_400 + 14_400))
        assertEquals("3 d 4 h", formatUptime(3 * 86_400 + 4 * 3_600 + 59))
        assertEquals("5 h 12 m", formatUptime(5 * 3_600 + 12 * 60))
    }

    @Test
    fun formatBytesCases() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("512 B", formatBytes(512))
        assertEquals("17.8 KB", formatBytes(18_234))
        assertEquals("32 MB", formatBytes(33_554_432))
        assertEquals("1 MB", formatBytes(1_048_576))
        assertEquals("1.5 GB", formatBytes(1_610_612_736))
    }

    @Test
    fun formatWindowCases() {
        assertEquals("1 min", formatWindow(60))
        assertEquals("15 min", formatWindow(900))
        assertEquals("1 h", formatWindow(3_600))
        assertEquals("90 s", formatWindow(90))
        assertEquals("3 s", formatWindow(3))
    }

    @Test
    fun bridgeHealthMatrix() {
        fun bridge(enabled: Boolean, healthy: Boolean?) = SystemBridgeDto(enabled = enabled, healthy = healthy)
        assertEquals(BridgeHealth.Healthy, bridgeHealthOf(bridge(true, true)))
        assertEquals(BridgeHealth.Unhealthy, bridgeHealthOf(bridge(true, false)))
        assertEquals(BridgeHealth.Unknown, bridgeHealthOf(bridge(true, null)))
        listOf(true, false, null).forEach { assertEquals(BridgeHealth.Disabled, bridgeHealthOf(bridge(false, it))) }
    }

    @Test
    fun bridgeErrorLabelsForEveryContractCode() {
        assertNull(bridgeErrorLabel(null))
        assertEquals(R.string.system_status_bridge_error_rpc_unavailable, bridgeErrorLabel("RPC_UNAVAILABLE"))
        assertEquals(R.string.system_status_bridge_error_rpc_timeout, bridgeErrorLabel("RPC_TIMEOUT"))
        assertEquals(R.string.system_status_bridge_error_upstream_unhealthy, bridgeErrorLabel("UPSTREAM_UNHEALTHY"))
        assertEquals(R.string.system_status_bridge_error_upstream_unreachable, bridgeErrorLabel("UPSTREAM_UNREACHABLE"))
        assertEquals(R.string.system_status_bridge_error_not_configured, bridgeErrorLabel("NOT_CONFIGURED"))
        assertEquals(R.string.system_status_bridge_error_other, bridgeErrorLabel("SOMETHING_NEW"))
        assertEquals(R.string.system_status_transport_native_rpc, transportLabel("native-rpc"))
        assertEquals(R.string.system_status_transport_openai_compatible, transportLabel("openai-compatible"))
        assertNull(transportLabel("grpc"))
        assertEquals(R.string.system_status_partition_ip, partitionLabel("ip"))
        assertEquals(R.string.system_status_partition_principal, partitionLabel("principal"))
        assertEquals(R.string.system_status_partition_other, partitionLabel("account"))
        assertEquals("Hermes", bridgeTypeLabel("hermes"))
        assertEquals("OpenClaw", bridgeTypeLabel("openclaw"))
    }

    @Test
    fun pluginMetricLinesSkipsNestedAndSensitive() {
        val metrics = Json.parseToJsonElement(
            """{"redactedMessages":1,"byKind":{"github_token":1},"apiToken":5}"""
        ) as JsonObject
        assertEquals(listOf("Redacted messages: 1"), pluginMetricLines(metrics))
        assertEquals(emptyList<String>(), pluginMetricLines(null))
        val many = Json.parseToJsonElement("""{"a":1,"b":2,"c":3,"d":4,"e":5,"label":"x"}""") as JsonObject
        assertEquals(4, pluginMetricLines(many).size)
    }

    @Test
    fun relativeTimeHandlesInvalidIso() {
        val now = java.time.Instant.parse("2026-11-03T10:32:00Z").toEpochMilli()
        assertEquals(120_000L, relativeTime("2026-11-03T10:30:00.000Z", now))
        assertNull(relativeTime("ISO", now))
        assertNull(relativeTime("", now))
        assertNull(relativeTime(null, now))
    }

    @Test
    fun failureMessages() {
        val now = 1_000_000L
        with(failureMessage(SystemStatusFailure.NotSupported, now, null)) {
            assertEquals(R.string.system_status_error_not_supported, title)
            assertEquals(R.string.system_status_error_not_supported_body, body)
        }
        assertEquals(FailureAction.Reconnect, failureMessage(SystemStatusFailure.Unauthenticated, now, null).action)
        assertEquals(R.string.system_status_error_forbidden, failureMessage(SystemStatusFailure.Forbidden, now, null).title)
        with(failureMessage(SystemStatusFailure.RateLimited(30), now, now + 12_400)) {
            assertEquals(R.string.system_status_error_rate_limited_wait, title)
            assertEquals(13L, waitSeconds)
            assertFalse(retryEnabled)
        }
        with(failureMessage(SystemStatusFailure.RateLimited(30), now, now - 1)) {
            assertEquals(R.string.system_status_error_rate_limited, title)
            assertTrue(retryEnabled)
        }
        assertEquals(
            R.string.system_status_error_unavailable_wait,
            failureMessage(SystemStatusFailure.Unavailable(503, 5), now, now + 5_000).title
        )
        assertEquals(
            R.string.system_status_error_unavailable,
            failureMessage(SystemStatusFailure.Unavailable(503, null), now, null).title
        )
        assertEquals(R.string.system_status_error_offline, failureMessage(SystemStatusFailure.Offline, now, null).title)
        assertEquals(R.string.system_status_error_invalid, failureMessage(SystemStatusFailure.InvalidResponse, now, null).title)
    }
}
