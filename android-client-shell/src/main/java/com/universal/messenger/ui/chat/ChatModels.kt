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
    /** Room row id; set for user and (since T3-F2) agent bubbles. */
    val messageId: Int = 0,
    /** T3-F2: offer "Edit" (or "Edit as new message") on the last user bubble. */
    val canEdit: Boolean = false,
    /** T3-F2: the edit copies the text into the composer instead of rewinding (non-native agents). */
    val editAsNewMessage: Boolean = false,
    /** T3-F2: offer "Regenerate response" on the newest agent bubble of the last turn. */
    val canRegenerate: Boolean = false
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
