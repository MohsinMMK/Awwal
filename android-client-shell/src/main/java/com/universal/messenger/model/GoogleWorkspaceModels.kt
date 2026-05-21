package com.universal.messenger.model

/** Mock-only Google Workspace card models for SDUI previews. No OAuth/API writes are represented here. */
data class GoogleMockAction(
    val id: String,
    val label: String,
    val confirmation: String,
    val payload: Map<String, String> = emptyMap()
)

data class GmailMessageCard(
    val id: String,
    val sender: String,
    val avatar: String,
    val avatarColor: String,
    val subject: String,
    val snippet: String,
    val date: String,
    val labels: List<String> = emptyList(),
    val action: GoogleMockAction = GoogleMockAction(
        id = "mock_summarize_email",
        label = "Summarize",
        confirmation = "Mock summary prepared. No Gmail message changed."
    )
)

data class GmailListCard(
    val title: String = "Workspace inbox",
    val subtitle: String = "Mock Gmail results",
    val messages: List<GmailMessageCard>
)

data class CalendarConflictCard(
    val title: String,
    val timeRange: String,
    val severity: String = "conflict",
    val detail: String
)

data class CalendarEventCard(
    val title: String,
    val timeRange: String,
    val location: String? = null,
    val status: String = "hold",
    val conflicts: List<CalendarConflictCard> = emptyList(),
    val action: GoogleMockAction? = GoogleMockAction(
        id = "mock_calendar_hold",
        label = "Acknowledge hold",
        confirmation = "Mock calendar hold acknowledged. No event created."
    )
)

data class GoogleApprovalCard(
    val title: String,
    val description: String,
    val approveAction: GoogleMockAction,
    val rejectAction: GoogleMockAction,
    val disclaimer: String = "Simulated approval only. No Google Workspace write occurs."
)
