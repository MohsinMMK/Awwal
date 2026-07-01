package com.universal.messenger.db

data class AgentInboxSummary(
    val agentId: String,
    val agentName: String,
    val agentDescription: String,
    val agentStatus: String,
    val sessionId: String,
    val sessionTitle: String,
    val previewText: String,
    val lastActivityAt: Long,
    val unreadCount: Int = 0,
    val pinned: Boolean = false,
    val archived: Boolean = false
)
