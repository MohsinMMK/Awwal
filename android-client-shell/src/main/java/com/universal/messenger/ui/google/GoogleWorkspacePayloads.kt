package com.universal.messenger.ui.google

import com.universal.messenger.model.CalendarConflictCard
import com.universal.messenger.model.CalendarEventCard
import com.universal.messenger.model.GmailListCard
import com.universal.messenger.model.GmailMessageCard
import com.universal.messenger.model.GoogleApprovalCard
import com.universal.messenger.model.GoogleMockAction
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal fun JsonObject.toGmailListCard(): GmailListCard {
    val messages = this["emails"]?.jsonArray?.mapNotNull { item ->
        val email = item as? JsonObject ?: return@mapNotNull null
        val sender = email.string("sender")
        val subject = email.string("subject")
        GmailMessageCard(
            id = email.string("id", default = subject.ifBlank { sender }),
            sender = sender,
            avatar = email.string("avatar", default = sender.take(2).uppercase()),
            avatarColor = email.string("avatarColor", default = "#2563EB"),
            subject = subject,
            snippet = email.string("snippet"),
            date = email.string("date"),
            labels = email["labels"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            action = email["action"]?.jsonObject?.toMockAction(
                defaultId = "mock_summarize_email",
                defaultLabel = "Summarize",
                defaultConfirmation = "Mock summary prepared. No Gmail message changed."
            ) ?: GoogleMockAction(
                id = "mock_summarize_email",
                label = "Summarize",
                confirmation = "Mock summary prepared. No Gmail message changed.",
                payload = mapOf("sender" to sender, "subject" to subject, "simulated" to "true")
            )
        )
    }.orEmpty()

    return GmailListCard(
        title = string("title", default = "Workspace inbox"),
        subtitle = string("subtitle", default = "Mock Gmail results"),
        messages = messages
    )
}

internal fun JsonObject.toCalendarEventCard(): CalendarEventCard {
    val title = string("title", default = "Calendar event")
    val timeRange = string("timeRange", default = "Time pending")
    return CalendarEventCard(
        title = title,
        timeRange = timeRange,
        location = stringOrNull("location"),
        status = string("status", default = "hold"),
        conflicts = this["conflicts"]?.jsonArray?.mapNotNull { item ->
            val conflict = item as? JsonObject ?: return@mapNotNull null
            CalendarConflictCard(
                title = conflict.string("title", default = "Calendar conflict"),
                timeRange = conflict.string("timeRange", default = timeRange),
                severity = conflict.string("severity", default = "conflict"),
                detail = conflict.string("detail", default = "Overlaps requested workspace action.")
            )
        }.orEmpty(),
        action = this["action"]?.jsonObject?.toMockAction(
            defaultId = "mock_calendar_hold",
            defaultLabel = "Acknowledge hold",
            defaultConfirmation = "Mock calendar hold acknowledged. No event created.",
            defaultPayload = mapOf("title" to title, "timeRange" to timeRange, "simulated" to "true")
        )
    )
}

internal fun JsonObject.toGoogleApprovalCard(): GoogleApprovalCard = GoogleApprovalCard(
    title = string("title", default = "Approve Google Workspace action"),
    description = string("description", default = "Review simulated action before continuing."),
    approveAction = this["approveAction"]?.jsonObject?.toMockAction(
        defaultId = "mock_approve_workspace_action",
        defaultLabel = "Approve mock action",
        defaultConfirmation = "Mock approval captured. No Workspace write sent."
    ) ?: GoogleMockAction(
        id = "mock_approve_workspace_action",
        label = "Approve mock action",
        confirmation = "Mock approval captured. No Workspace write sent.",
        payload = mapOf("simulated" to "true")
    ),
    rejectAction = this["rejectAction"]?.jsonObject?.toMockAction(
        defaultId = "mock_reject_workspace_action",
        defaultLabel = "Dismiss",
        defaultConfirmation = "Mock action dismissed. Nothing changed."
    ) ?: GoogleMockAction(
        id = "mock_reject_workspace_action",
        label = "Dismiss",
        confirmation = "Mock action dismissed. Nothing changed.",
        payload = mapOf("simulated" to "true")
    ),
    disclaimer = string("disclaimer", default = "Simulated approval only. No Google Workspace write occurs.")
)

private fun JsonObject.toMockAction(
    defaultId: String,
    defaultLabel: String,
    defaultConfirmation: String,
    defaultPayload: Map<String, String> = mapOf("simulated" to "true")
): GoogleMockAction = GoogleMockAction(
    id = string("id", default = defaultId),
    label = string("label", default = defaultLabel),
    confirmation = string("confirmation", default = defaultConfirmation),
    payload = (this["payload"] as? JsonObject)?.entries?.associate { (key, value) ->
        key to value.jsonPrimitive.content
    } ?: defaultPayload
)

private fun JsonObject.string(key: String, default: String = ""): String =
    this[key]?.jsonPrimitive?.contentOrNull ?: default

private fun JsonObject.stringOrNull(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull
