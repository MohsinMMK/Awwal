package com.universal.messenger.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "chat_messages",
    indices = [
        Index(value = ["gatewayConfigId", "agentId", "sessionId", "timestamp"]),
        Index(value = ["gatewayConfigId", "senderType", "deliveryStatus", "timestamp"]),
        Index(
            value = ["gatewayConfigId", "agentId", "sessionId", "remoteMessageId"],
            unique = true
        )
    ]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val gatewayConfigId: String,
    val agentId: String = "hermes",
    val sessionId: String = "default",
    val senderType: String, // "USER" or "AGENT" or "UI"
    val textContent: String?,
    val cardId: String?,
    val cardSchema: String?, // for dynamic card JSON representations
    val timestamp: Long,
    val deliveryStatus: String = "sent", // sending, sent, failed, queued
    val retryCount: Int = 0,
    val clientRequestId: String = "",
    val deliveryUpdatedAt: Long = timestamp,
    val remoteMessageId: String? = null
)
