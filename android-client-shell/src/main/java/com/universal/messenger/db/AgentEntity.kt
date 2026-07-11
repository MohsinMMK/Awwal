package com.universal.messenger.db

import androidx.room.Entity

@Entity(
    tableName = "agents",
    primaryKeys = ["gatewayConfigId", "agentId"]
)
data class AgentEntity(
    val gatewayConfigId: String,
    val agentId: String,
    val name: String,
    val avatarUrl: String,
    val description: String,
    val endpoint: String,
    val agentType: String = "hermes",
    val status: String = "connected",
    val capabilities: String = "",
    val runtimeCapabilitiesJson: String = "",
    val validatedAt: Long = 0L
)
