package com.universal.messenger.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "thoughts",
    indices = [Index(value = ["gatewayConfigId", "agentId", "sessionId", "timestamp"])]
)
data class ThoughtEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val gatewayConfigId: String,
    val agentId: String = "hermes",
    val sessionId: String = "default",
    val state: String, // "SUCCESS", "RUNNING", "FAILED"
    val activity: String,
    val thought: String?,
    val connector: String?,
    val category: String? = null,
    val runId: String? = null,
    val eventId: String? = null,
    val toolName: String? = null,
    val status: String? = null,
    val durationMs: Long? = null,
    val timestamp: Long
)
