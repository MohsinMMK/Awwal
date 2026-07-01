package com.universal.messenger.db

import androidx.room.Entity

@Entity(
    tableName = "agent_sessions",
    primaryKeys = ["agentId", "sessionId"]
)
data class AgentSessionEntity(
    val agentId: String,
    val sessionId: String,
    val title: String,
    val summary: String = "",
    val status: String = "active",
    val createdAt: Long = 0L,
    val lastActivityAt: Long = 0L,
    val pinned: Boolean = false,
    val archived: Boolean = false
)

