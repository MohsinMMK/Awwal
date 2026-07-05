package com.universal.messenger.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val agentId: String = "hermes",
    val sessionId: String = "default",
    val senderType: String, // "USER" or "AGENT" or "UI"
    val textContent: String?,
    val cardId: String?,
    val cardSchema: String?, // for dynamic card JSON representations
    val timestamp: Long,
    val deliveryStatus: String = "sent", // sending, sent, failed, queued, attachment_failed
    val retryCount: Int = 0,
    val clientRequestId: String = ""
)
