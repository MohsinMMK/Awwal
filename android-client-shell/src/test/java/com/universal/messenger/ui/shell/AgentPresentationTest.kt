package com.universal.messenger.ui.shell

import com.universal.messenger.model.AgentRuntimeCapabilities
import org.junit.Assert.assertEquals
import org.junit.Test

/** T5-F3: pure agent presentation helpers. */
class AgentPresentationTest {
    @Test
    fun agentDisplayNameUsesAlias() {
        assertEquals("My Hermes", agentDisplayName("hermes", "Hermes", mapOf("hermes" to "My Hermes")))
        assertEquals("Hermes", agentDisplayName("hermes", "Hermes", emptyMap()))
        assertEquals("Hermes", agentDisplayName("hermes", "Hermes", mapOf("hermes" to " ")))
        assertEquals("OpenClaw", agentDisplayName("openclaw", "OpenClaw", mapOf("hermes" to "My Hermes")))
    }

    @Test
    fun capabilityChipsOrderAndOnlyTrueFlags() {
        val chips = capabilityChips(AgentRuntimeCapabilities.fromCapabilities(listOf("chat", "approvals", "vision")))
        assertEquals(listOf("streaming", "approvals", "images", "vision"), chips.map { it.id })
        assertEquals(emptyList<CapabilityChip>(), capabilityChips(AgentRuntimeCapabilities()))
        val all = capabilityChips(
            AgentRuntimeCapabilities.fromCapabilities(
                listOf("chat", "runs", "commands", "actions", "approvals", "sessions", "thoughts", "tools",
                    "skills", "toolsets", "memory", "sdui", "files", "images", "vision")
            )
        )
        assertEquals(
            listOf("streaming", "runs", "runStop", "commands", "actions", "approvals", "sessions", "toolProgress",
                "tools", "skills", "toolsets", "memory", "sdui", "files", "images", "vision"),
            all.map { it.id }
        )
    }

    @Test
    fun statusSemanticMapping() {
        listOf("connected", "Online", " ready ").forEach { assertEquals(StatusSemantic.Positive, agentStatusSemantic(it)) }
        listOf("offline", "ERROR", "failed").forEach { assertEquals(StatusSemantic.Negative, agentStatusSemantic(it)) }
        listOf("", "starting", "degraded").forEach { assertEquals(StatusSemantic.Pending, agentStatusSemantic(it)) }
        assertEquals("Unknown", agentStatusLabel("", unknownLabel = "Unknown"))
        assertEquals("Inconnu", agentStatusLabel("  ", unknownLabel = "inconnu"))
        assertEquals("Connected", agentStatusLabel("connected", unknownLabel = "Unknown"))
    }
}
