package com.universal.messenger.ui.shell

import com.universal.messenger.db.AgentEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeInboxPresentationTest {
    @Test
    fun activeCountLabelHandlesSingularAndPlural() {
        assertEquals("No active chats", homeInboxActiveCountLabel(0))
        assertEquals("1 active chat", homeInboxActiveCountLabel(1))
        assertEquals("3 active chats", homeInboxActiveCountLabel(3))
    }

    @Test
    fun agentRailFallsBackToDefaultCatalogWhenNoAgentsRegistered() {
        val entries = homeAgentRailEntries(emptyList())

        assertEquals(listOf("hermes", "openclaw", "aether"), entries.map { it.agentId })
        assertEquals(listOf("Hermes", "OpenClaw", "Aether"), entries.map { it.displayName })
    }

    @Test
    fun agentRailUsesRegisteredAgentsWhenPresent() {
        val entries = homeAgentRailEntries(
            listOf(
                AgentEntity(
                    agentId = "custom",
                    name = "Custom Agent",
                    avatarUrl = "",
                    description = "Test",
                    endpoint = "http://localhost/custom"
                )
            )
        )

        assertEquals(1, entries.size)
        assertEquals("custom", entries.single().agentId)
        assertEquals("Custom Agent", entries.single().displayName)
    }
}