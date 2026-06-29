package com.universal.messenger.ui.shell

import com.universal.messenger.db.AgentEntity
import com.universal.messenger.ui.agents.MockAgentCatalog

internal fun homeInboxActiveCountLabel(activeChatCount: Int): String =
    when (activeChatCount) {
        0 -> "No active chats"
        1 -> "1 active chat"
        else -> "$activeChatCount active chats"
    }

internal fun homeAgentRailEntries(agents: List<AgentEntity>): List<HomeAgentRailEntry> {
    val resolvedAgents = agents.ifEmpty {
        MockAgentCatalog.defaultAgents.map { picker ->
            AgentEntity(
                agentId = picker.agentId,
                name = picker.name,
                avatarUrl = "",
                description = picker.description,
                endpoint = ""
            )
        }
    }
    return resolvedAgents.map { agent ->
        HomeAgentRailEntry(
            agentId = agent.agentId,
            displayName = agent.name
        )
    }
}

internal data class HomeAgentRailEntry(
    val agentId: String,
    val displayName: String
)