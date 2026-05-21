package com.universal.messenger.ui.agents

import androidx.compose.runtime.Immutable
import com.universal.messenger.db.AgentEntity

@Immutable
data class AgentPickerModel(
    val agentId: String,
    val name: String,
    val description: String,
    val taskTags: List<String>,
    val accent: AgentAccent,
    val initials: String = name.agentInitials()
)

@Immutable
data class AgentAccent(
    val label: String,
    val tone: AgentTone
)

enum class AgentTone {
    Slate,
    Success,
    Warning
}

fun AgentEntity.toAgentPickerModel(
    metadata: AgentCatalogMetadata = AgentCatalogMetadata.forAgent(agentId)
): AgentPickerModel = AgentPickerModel(
    agentId = agentId,
    name = name,
    description = description,
    taskTags = metadata.taskTags,
    accent = metadata.accent
)

private fun String.agentInitials(): String =
    split(" ", "-", "_")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifBlank { take(2).uppercase() }
