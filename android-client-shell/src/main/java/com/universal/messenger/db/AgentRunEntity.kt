package com.universal.messenger.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "agent_runs",
    foreignKeys = [
        ForeignKey(
            entity = ChatMessageEntity::class,
            parentColumns = ["id"],
            childColumns = ["messageId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["messageId"], unique = true),
        Index(value = ["gatewayConfigId", "agentId", "sessionId", "updatedAt"])
    ]
)
data class AgentRunEntity(
    @PrimaryKey val localRunId: String,
    val clientRequestId: String,
    val messageId: Int,
    val gatewayConfigId: String,
    val agentId: String,
    val sessionId: String,
    val runId: String? = null,
    val phase: String,
    val startedAt: Long,
    val updatedAt: Long,
    val completedAt: Long? = null,
    val currentActivity: String? = null,
    val activityStepsJson: String = "[]",
    val partialResponse: String = "",
    val terminalError: String? = null
)
