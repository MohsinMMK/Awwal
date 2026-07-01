package com.universal.messenger.ui.chat

import com.universal.messenger.viewmodel.ChatMessage

fun buildConversationShareText(agentName: String, messages: List<ChatMessage>): String {
    if (messages.isEmpty()) {
        return "Awwal conversation with $agentName\n(no messages yet)"
    }
    val lines = messages.mapNotNull { message ->
        when (message) {
            is ChatMessage.User -> "You: ${message.text.trim()}"
            is ChatMessage.AgentText -> "$agentName: ${message.text.trim()}"
            is ChatMessage.Command -> "Command: ${message.text.trim()}"
            is ChatMessage.GenerativeUiCard -> "$agentName: [card ${message.cardId}]"
        }
    }
    return buildString {
        appendLine("Awwal conversation with $agentName")
        appendLine("---")
        lines.forEach { appendLine(it) }
    }.trimEnd()
}