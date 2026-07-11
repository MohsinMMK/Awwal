package com.universal.messenger.model

data class EmptyTimelineState(
    val title: String = "Start a conversation",
    val message: String = "Ask your connected agent to help with this conversation.",
    val suggestions: List<String> = listOf(
        "What can you do?",
        "Help me plan my next task",
        "Show available tools"
    )
)

data class OfflineModeState(
    val enabled: Boolean = true,
    val label: String = "Mock mode",
    val detail: String = "Local prototype data. No OAuth writes or live network required."
)

data class NoAgentSelectedState(
    val title: String = "Choose an agent",
    val message: String = "Connect or select an agent to start a focused thread.",
    val actionLabel: String = "Open agent picker"
)
