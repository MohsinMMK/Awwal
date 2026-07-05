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
            taskTags = listOf("Chat", "Tools", "Reasoning"),
            accent = AgentAccent(label = "Adaptive", tone = AgentTone.Slate)
        ),
        "openclaw" to AgentCatalogMetadata(
            taskTags = listOf("Systems", "Debug", "Automation"),
            accent = AgentAccent(label = "Operator", tone = AgentTone.Success)
        )
    )

    val defaultAgents: List<AgentPickerModel> = listOf(
        AgentEntity(
            agentId = "hermes",
            name = "Hermes",
            avatarUrl = "",
            description = "Self-learning agent",
            endpoint = ""
        ),
        AgentEntity(
            agentId = "openclaw",
            name = "OpenClaw",
            avatarUrl = "",
            description = "System Specialist",
            endpoint = ""
        )
    ).map { it.toAgentPickerModel() }
}
