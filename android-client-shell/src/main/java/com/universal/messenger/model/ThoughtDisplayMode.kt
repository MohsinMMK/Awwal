package com.universal.messenger.model

/**
 * User-facing controls for mock agent activity visibility.
 * These modes show mock activity logs only; private model internals stay hidden.
 */
enum class ThoughtDisplayMode(
    val label: String,
    val description: String
) {
    Hidden(
        label = "Hidden",
        description = "Hide activity section"
    ),
    CollapsedLogs(
        label = "Collapsed Logs",
        description = "Show latest activity and count"
    ),
    LivePipeline(
        label = "Live Pipeline",
        description = "Show focused live activity card"
    ),
    FullTimeline(
        label = "Full Timeline",
        description = "Show all activity logs"
    )
}
