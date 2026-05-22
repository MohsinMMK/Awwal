package com.universal.messenger.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "thoughts")
data class ThoughtEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val agentId: String = "hermes",
    val sessionId: String = "default",
    val state: String, // "SUCCESS", "RUNNING", "FAILED"
    val activity: String,
    val thought: String?,
    val connector: String?,
    val timestamp: Long
)
