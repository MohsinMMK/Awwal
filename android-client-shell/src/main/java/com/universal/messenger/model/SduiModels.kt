package com.universal.messenger.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Stable SDUI widget type names shared by gateway mocks and Compose renderer. */
@Serializable
enum class SduiWidgetType(val wireName: String) {
    @SerialName("card") Card("card"),
    @SerialName("text") Text("text"),
    @SerialName("row") Row("row"),
    @SerialName("column") Column("column"),
    @SerialName("button") Button("button"),
    @SerialName("flight_option") FlightOption("flight_option"),
    @SerialName("status_banner") StatusBanner("status_banner"),
    @SerialName("integration_badge") IntegrationBadge("integration_badge"),
    @SerialName("map_itinerary") MapItinerary("map_itinerary"),
    @SerialName("gmail_list") GmailList("gmail_list"),
    @SerialName("calendar_event") CalendarEvent("calendar_event"),
    @SerialName("google_action_approval") GoogleActionApproval("google_action_approval"),
    @SerialName("file_ocr_card") FileOcrCard("file_ocr_card"),
    @SerialName("expense_chart") ExpenseChart("expense_chart");

    companion object {
        fun fromWireName(type: String?): SduiWidgetType? = entries.firstOrNull { it.wireName == type }
    }
}

@Serializable
data class SduiWidgetEnvelope(
    val type: String,
    val id: String? = null,
    val version: Int = 1,
    val payload: JsonObject? = null,
    val metadata: Map<String, String> = emptyMap()
)

@Serializable
data class SduiAction(
    val id: String,
    val label: String,
    val payload: Map<String, String> = emptyMap()
)

@Serializable
data class SduiTextPayload(
    val text: String,
    val style: String = "body"
)

@Serializable
data class SduiEmailItem(
    val sender: String,
    val avatar: String,
    val avatarColor: String,
    val subject: String,
    val snippet: String,
    val date: String
)

@Serializable
data class SduiItineraryPayload(
    val origin: String,
    val destination: String,
    val duration: String
)

@Serializable
data class SduiExpenseCategory(
    val name: String,
    val amount: String,
    val ratio: Float,
    val color: String
)

@Serializable
data class SduiCalendarEventPayload(
    val title: String,
    val timeRange: String,
    val location: String? = null,
    val action: SduiAction? = null
)

@Serializable
data class SduiFileOcrPayload(
    val fileName: String,
    val fileType: String,
    val summary: String,
    val extractedFields: Map<String, String> = emptyMap()
)
