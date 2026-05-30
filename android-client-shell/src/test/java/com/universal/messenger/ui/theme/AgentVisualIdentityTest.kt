package com.universal.messenger.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Test

class AgentVisualIdentityTest {
    @Test
    fun knownAgentsUseStableMessengerIdentities() {
        assertEquals("H", agentVisualIdentityFor("hermes", "Hermes").initials)
        assertEquals("mint", agentVisualIdentityFor("hermes", "Hermes").accentName)

        assertEquals("A", agentVisualIdentityFor("aether", "Aether").initials)
        assertEquals("gold", agentVisualIdentityFor("aether", "Aether").accentName)

        assertEquals("O", agentVisualIdentityFor("openclaw", "OpenClaw").initials)
        assertEquals("lavender", agentVisualIdentityFor("openclaw", "OpenClaw").accentName)
    }

    @Test
    fun unknownAgentFallsBackToDisplayNameInitial() {
        val identity = agentVisualIdentityFor("custom-agent", "Nova Desk")

        assertEquals("N", identity.initials)
        assertEquals("coral", identity.accentName)
    }
}
