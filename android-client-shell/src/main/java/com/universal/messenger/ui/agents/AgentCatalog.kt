package com.universal.messenger.ui.agents

import androidx.compose.runtime.Immutable
import com.universal.messenger.db.AgentEntity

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
            taskTags = listOf("Travel", "Calendar", "Inbox"),
            accent = AgentAccent(label = "Coordinator", tone = AgentTone.Slate)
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
        AgentEntity(
            agentId = "hermes",
            name = "Hermes",
            avatarUrl = "",
            description = "Calendar & Travel",
            endpoint = ""
        ),
        AgentEntity(
            agentId = "openclaw",
            name = "OpenClaw",
            avatarUrl = "",
            description = "System Specialist",
            endpoint = ""
        ),
        AgentEntity(
            agentId = "aether",
            name = "Aether",
            avatarUrl = "",
            description = "Budget Analyst",
            endpoint = ""
        )
    ).map { it.toAgentPickerModel() }
}
