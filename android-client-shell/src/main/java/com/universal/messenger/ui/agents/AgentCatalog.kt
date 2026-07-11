package com.universal.messenger.ui.agents

import androidx.compose.runtime.Immutable

@Immutable
data class AgentCatalogMetadata(
    val taskTags: List<String>,
    val accent: AgentAccent
) {
    companion object {
        fun forAgent(agentId: String): AgentCatalogMetadata =
            MockAgentCatalog.metadataById[agentId] ?: AgentCatalogMetadata(
                taskTags = listOf("General"),
                accent = AgentAccent(label = "Adaptive", tone = AgentTone.Slate)
            )
    }
}

object MockAgentCatalog {
    val metadataById: Map<String, AgentCatalogMetadata> = mapOf(
        "hermes" to AgentCatalogMetadata(
            taskTags = listOf("Chat", "Tools", "Reasoning"),
            accent = AgentAccent(label = "Adaptive", tone = AgentTone.Slate)
        ),
        "openclaw" to AgentCatalogMetadata(
            taskTags = listOf("Systems", "Debug", "Automation"),
            accent = AgentAccent(label = "Operator", tone = AgentTone.Success)
        ),
        "aether" to AgentCatalogMetadata(
            taskTags = listOf("Budget", "Analysis", "Planning"),
            accent = AgentAccent(label = "Analyst", tone = AgentTone.Warning)
        )
    )

    val defaultAgents: List<AgentPickerModel> = listOf(
        AgentPickerModel(
            agentId = "hermes",
            name = "Hermes",
            description = "Self-learning agent",
            taskTags = metadataById.getValue("hermes").taskTags,
            accent = metadataById.getValue("hermes").accent
        ),
        AgentPickerModel(
            agentId = "openclaw",
            name = "OpenClaw",
            description = "System Specialist",
            taskTags = metadataById.getValue("openclaw").taskTags,
            accent = metadataById.getValue("openclaw").accent
        ),
        AgentPickerModel(
            agentId = "aether",
            name = "Aether",
            description = "Budget Analyst",
            taskTags = metadataById.getValue("aether").taskTags,
            accent = metadataById.getValue("aether").accent
        )
    )
}
