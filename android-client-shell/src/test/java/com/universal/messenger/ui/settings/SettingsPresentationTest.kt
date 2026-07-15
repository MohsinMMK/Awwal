package com.universal.messenger.ui.settings

import com.universal.messenger.viewmodel.GatewayConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsPresentationTest {
    @Test
    fun gatewayStatusShortLabelsAreCompact() {
        assertEquals("Unknown", gatewayStatusShortLabel(GatewayConnectionStatus.Unknown))
        assertEquals("Checking", gatewayStatusShortLabel(GatewayConnectionStatus.Checking))
        assertEquals("Online", gatewayStatusShortLabel(GatewayConnectionStatus.Online))
        assertEquals("Reconnect", gatewayStatusShortLabel(GatewayConnectionStatus.NeedsReconnect))
        assertEquals("Offline", gatewayStatusShortLabel(GatewayConnectionStatus.Offline))
    }
}
