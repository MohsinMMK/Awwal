package com.universal.messenger.model

/**
 * User-facing controls for Hermes activity visibility.
 * Conversation stays clean; diagnostics live in Settings.
 */
enum class ThoughtDisplayMode(
    val label: String,
    val description: String
) {
    Hidden(
        label = "Hidden",
        description = "Hide Hermes activity everywhere except raw chat output."
    ),
    CollapsedLogs(
        label = "Compact",
        description = "Show subtle chat status plus latest activity summary in Settings."
    ),
    LivePipeline(
        label = "Live",
        description = "Show subtle chat status plus focused live activity in Settings."
    ),
    FullTimeline(
        label = "Full",
        description = "Show subtle chat status plus full activity timeline in Settings."
    )
}
