package com.universal.messenger.ui.shell

import com.universal.messenger.viewmodel.VaultPairingTokenUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CapabilitySelectionTest {
    @Test
    fun parseCapabilitiesTrimsAndDropsBlankEntries() {
        assertEquals(
            listOf("chat", "files", "voice"),
            parseCapabilities(" chat, files,, voice ")
        )
    }

    @Test
    fun toggleCapabilityAddsAndRemovesKnownCapability() {
        assertEquals("chat,files", toggleCapability("chat", "files"))
        assertEquals("files", toggleCapability("chat,files", "chat"))
    }

    @Test
    fun defaultAgentEndpointUsesBridgePathForRemoteGateway() {
        assertEquals(
            "https://awwal.example.com/agents/hermes",
            defaultAgentEndpoint("hermes", "https://awwal.example.com")
        )
        assertEquals(
            "https://awwal.example.com/agents/openclaw",
            defaultAgentEndpoint("openclaw", "https://awwal.example.com/")
        )
    }

    @Test
    fun defaultAgentEndpointUsesMockPathForLocalGateway() {
        assertEquals(
            "http://10.0.2.2:3000/api/mock-agents/hermes",
            defaultAgentEndpoint("hermes", "http://10.0.2.2:3000")
        )
    }

    @Test
    fun connectionJsonUsesConfiguredGatewayUrl() {
        val token = VaultPairingTokenUi(
            tokenId = "token-1",
            label = "Hermes VPS",
            token = "um_secret",
            agentType = "hermes",
            capabilities = listOf("chat"),
            createdAt = 1_000L,
            claimedAt = null
        )

        val json = buildAwwalConnectionJson(token, "https://awwal.example.com/")

        assertFalse(json.contains("localhost:3000"))
        assertEquals(
            """
            {
              "tokenId": "token-1",
              "secret": "um_secret",
              "gatewayUrl": "https://awwal.example.com",
              "agentType": "hermes",
              "capabilities": ["chat"]
            }
            """.trimIndent(),
            json
        )
    }
}
