package com.universal.messenger.model

/**
 * User-facing controls for agent activity visibility in chat.
 */
enum class ThoughtDisplayMode(
    val label: String,
    val description: String
) {
    Hidden(
        label = "Hidden",
        description = "Hide agent reasoning and tool activity."
    ),
    CollapsedLogs(
        label = "Compact",
        description = "Show a subtle status and the latest activity."
    ),
    LivePipeline(
        label = "Live",
        description = "Show focused activity while the agent works."
    ),
    FullTimeline(
        label = "Full",
        description = "Show the complete activity timeline in chat."
    )
}
