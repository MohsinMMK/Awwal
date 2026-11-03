package com.universal.messenger.db

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "agent_sessions",
    primaryKeys = ["gatewayConfigId", "agentId", "sessionId"],
    indices = [Index(value = ["gatewayConfigId", "agentId", "lastActivityAt"])]
)
data class AgentSessionEntity(
    val gatewayConfigId: String,
    val agentId: String,
    val sessionId: String,
    val title: String,
    val summary: String = "",
    val status: String = "active",
    val createdAt: Long = 0L,
    val lastActivityAt: Long = 0L,
    val pinned: Boolean = false,
    val archived: Boolean = false,
    val source: String = "awwal_local",
    val parentSessionId: String? = null,
    val messageCount: Int = 0,
    val isRemote: Boolean = false,
    val canDelete: Boolean = true,
    val remoteSyncedAt: Long? = null,
    /** T4-F1: agent messages newer than this count as unread (Room v11). */
    val lastReadAt: Long = 0L
)
