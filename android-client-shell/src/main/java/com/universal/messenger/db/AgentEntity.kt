package com.universal.messenger.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "agents")
data class AgentEntity(
    @PrimaryKey val agentId: String,
    val name: String,
    val avatarUrl: String,
    val description: String,
    val endpoint: String
)
