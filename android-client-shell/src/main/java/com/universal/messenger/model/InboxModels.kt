package com.universal.messenger.model

import com.universal.messenger.db.AgentInboxSummary

enum class InboxFilter {
    All,
    Pinned,
    Archived
}

fun filterInboxSummaries(
    summaries: List<AgentInboxSummary>,
    filter: InboxFilter,
    query: String
): List<AgentInboxSummary> {
    val normalizedQuery = query.trim().lowercase()
    return summaries
        .asSequence()
        .filter { summary ->
            when (filter) {
                InboxFilter.All -> !summary.archived
                InboxFilter.Pinned -> summary.pinned && !summary.archived
                InboxFilter.Archived -> summary.archived
            }
        }
        .filter { summary ->
            if (normalizedQuery.isBlank()) return@filter true
            listOf(
                summary.sessionTitle,
                summary.previewText,
                summary.agentName,
                summary.agentDescription
            ).any { field -> field.lowercase().contains(normalizedQuery) }
        }
        .sortedWith(
            compareByDescending<AgentInboxSummary> { it.pinned && !it.archived }
                .thenByDescending { it.lastActivityAt }
        )
        .toList()
}