package com.universal.messenger.model

data class EmptyTimelineState(
    val title: String = "Ready when you are",
    val message: String = "Ask Hermes to plan travel, summarize receipts, or compare budget options.",
    val suggestions: List<String> = listOf(
        "Find a flight to LAX tomorrow",
        "Summarize my latest receipts",
        "Compare this trip budget"
    )
)

data class OfflineModeState(
    val enabled: Boolean = true,
    val label: String = "Mock mode",
    val detail: String = "Local prototype data. No OAuth writes or live network required."
)

data class NoAgentSelectedState(
    val title: String = "Choose an agent",
    val message: String = "Pick Hermes, OpenClaw, or Aether to start a focused thread.",
    val actionLabel: String = "Open agent picker"
)
