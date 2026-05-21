package com.universal.messenger.ui.chat

enum class ChatMessageAuthor {
    User,
    Assistant
}

data class ChatMessageUi(
    val id: String,
    val author: ChatMessageAuthor,
    val text: String,
    val timestamp: String,
    val isStreaming: Boolean = false
)

val HermesMockMessages = listOf(
    ChatMessageUi(
        id = "user-flight-request",
        author = ChatMessageAuthor.User,
        text = "Can you find me a non-stop flight from JFK to LAX tomorrow afternoon?",
        timestamp = "13:40"
    ),
    ChatMessageUi(
        id = "assistant-flight-summary",
        author = ChatMessageAuthor.Assistant,
        text = "I've searched across sabre_api and analyzed 12 flight options. Here is the best direct flight matching your timeline and preferences:",
        timestamp = "13:41"
    )
)
