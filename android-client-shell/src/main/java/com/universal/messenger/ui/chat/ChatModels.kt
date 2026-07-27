package com.universal.messenger.ui.chat

import kotlinx.serialization.json.JsonObject

enum class ChatMessageAuthor {
    User,
    Assistant
}

data class ChatMessageUi(
    val id: String,
    val author: ChatMessageAuthor,
    val text: String,
    val timestamp: String,
    val isStreaming: Boolean = false,
    val showStreamingCursor: Boolean = isStreaming,
    val authorLabel: String? = null,
    val showAuthorLabel: Boolean = true,
    val deliveryStatus: String = "sent",
    val retryCount: Int = 0,
    val messageId: Int = 0
)

sealed interface ChatTimelineItem {
    val id: String

    data class Bubble(val message: ChatMessageUi) : ChatTimelineItem {
        override val id: String = message.id
    }

    data class SduiCard(
        override val id: String,
        val schema: JsonObject
    ) : ChatTimelineItem

    data class CommandEvent(
        override val id: String,
        val text: String
    ) : ChatTimelineItem

    data class RunActivity(
        val activity: com.universal.messenger.model.RunActivityUiState
    ) : ChatTimelineItem {
        override val id: String = "run-${activity.stableId}"
    }
}

fun List<ChatMessageUi>.toBubbleTimelineItems(): List<ChatTimelineItem> =
    map { ChatTimelineItem.Bubble(it) }
