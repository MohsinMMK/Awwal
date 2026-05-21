package com.universal.messenger.ui.sdui

import com.universal.messenger.model.SduiWidgetType
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object SduiMockPayloads {
    fun itineraryCard(): JsonObject = widget(
        type = SduiWidgetType.MapItinerary,
        payload = JsonObject(
            mapOf(
                "origin" to JsonPrimitive("JFK"),
                "destination" to JsonPrimitive("LAX"),
                "duration" to JsonPrimitive("6h 15m")
            )
        )
    )

    fun gmailListCard(): JsonObject = widget(
        type = SduiWidgetType.GmailList,
        payload = JsonObject(
            mapOf(
                "emails" to JsonArray(
                    listOf(
                        JsonObject(
                            mapOf(
                                "sender" to JsonPrimitive("Avery Quinn"),
                                "avatar" to JsonPrimitive("AQ"),
                                "avatarColor" to JsonPrimitive("#2563EB"),
                                "subject" to JsonPrimitive("Receipt ready for expense review"),
                                "snippet" to JsonPrimitive("Your hotel receipt was attached and tagged for OCR extraction."),
                                "date" to JsonPrimitive("09:42"),
                                "labels" to JsonArray(listOf(JsonPrimitive("Receipt"), JsonPrimitive("Needs review"))),
                                "action" to JsonObject(
                                    mapOf(
                                        "id" to JsonPrimitive("mock_summarize_email"),
                                        "label" to JsonPrimitive("Summarize"),
                                        "confirmation" to JsonPrimitive("Mock email summary ready. No Gmail changes made."),
                                        "payload" to JsonObject(mapOf("simulated" to JsonPrimitive("true")))
                                    )
                                )
                            )
                        )
                    )
                )
            )
        )
    )

    fun expenseChartCard(): JsonObject = widget(
        type = SduiWidgetType.ExpenseChart,
        payload = JsonObject(
            mapOf(
                "total" to JsonPrimitive("\$1,240"),
                "categories" to JsonArray(
                    listOf(
                        expenseCategory("Flights", "\$620", 0.5f, "#10B981"),
                        expenseCategory("Hotels", "\$420", 0.34f, "#60A5FA"),
                        expenseCategory("Meals", "\$200", 0.16f, "#F59E0B")
                    )
                )
            )
        )
    )

    fun calendarEventCard(): JsonObject = widget(
        type = SduiWidgetType.CalendarEvent,
        payload = JsonObject(
            mapOf(
                "title" to JsonPrimitive("Flight hold window"),
                "timeRange" to JsonPrimitive("Tue 8:00 AM – 9:00 AM"),
                "location" to JsonPrimitive("Google Calendar"),
                "status" to JsonPrimitive("hold"),
                "conflicts" to JsonArray(
                    listOf(
                        JsonObject(
                            mapOf(
                                "title" to JsonPrimitive("Focus block"),
                                "timeRange" to JsonPrimitive("Tue 8:30 AM – 9:15 AM"),
                                "severity" to JsonPrimitive("soft conflict"),
                                "detail" to JsonPrimitive("Mock conflict from local preview data; no calendar query performed.")
                            )
                        )
                    )
                ),
                "action" to JsonObject(
                    mapOf(
                        "id" to JsonPrimitive("mock_acknowledge_calendar_hold"),
                        "label" to JsonPrimitive("Acknowledge hold"),
                        "confirmation" to JsonPrimitive("Mock calendar hold acknowledged. No event created."),
                        "payload" to JsonObject(mapOf("simulated" to JsonPrimitive("true")))
                    )
                )
            )
        )
    )

    fun googleApprovalCard(): JsonObject = widget(
        type = SduiWidgetType.GoogleActionApproval,
        payload = JsonObject(
            mapOf(
                "title" to JsonPrimitive("Send draft reply?"),
                "description" to JsonPrimitive("Hermes can stage a mock reply for your review. This preview never sends Gmail messages."),
                "approveAction" to JsonObject(
                    mapOf(
                        "id" to JsonPrimitive("mock_approve_gmail_reply"),
                        "label" to JsonPrimitive("Approve mock"),
                        "confirmation" to JsonPrimitive("Mock approval captured. Draft not sent."),
                        "payload" to JsonObject(mapOf("simulated" to JsonPrimitive("true")))
                    )
                ),
                "rejectAction" to JsonObject(
                    mapOf(
                        "id" to JsonPrimitive("mock_reject_gmail_reply"),
                        "label" to JsonPrimitive("Dismiss"),
                        "confirmation" to JsonPrimitive("Mock action dismissed. Nothing changed."),
                        "payload" to JsonObject(mapOf("simulated" to JsonPrimitive("true")))
                    )
                )
            )
        )
    )

    fun fileOcrCard(): JsonObject = widget(
        type = SduiWidgetType.FileOcrCard,
        payload = JsonObject(
            mapOf(
                "fileName" to JsonPrimitive("receipt_snapshot.jpg"),
                "fileType" to JsonPrimitive("image/jpeg"),
                "summary" to JsonPrimitive("OCR found merchant, date, and total fields."),
                "extractedFields" to JsonObject(
                    mapOf(
                        "merchant" to JsonPrimitive("Nobu"),
                        "total" to JsonPrimitive("\$184.22"),
                        "date" to JsonPrimitive("May 21")
                    )
                )
            )
        )
    )

    fun flightBookingCard(): JsonObject = widget(
        type = SduiWidgetType.Card,
        payload = JsonObject(
            mapOf(
                "title" to JsonPrimitive("Available Flight Options"),
                "children" to JsonArray(
                    listOf(
                        widget(
                            type = SduiWidgetType.FlightOption,
                            payload = JsonObject(
                                mapOf(
                                    "airline" to JsonPrimitive("Delta"),
                                    "price" to JsonPrimitive("\$420"),
                                    "duration" to JsonPrimitive("6h 15m"),
                                    "departure" to JsonPrimitive("JFK"),
                                    "arrival" to JsonPrimitive("LAX")
                                )
                            )
                        )
                    )
                )
            )
        )
    )

    private fun widget(type: SduiWidgetType, payload: JsonObject): JsonObject = JsonObject(
        mapOf(
            "type" to JsonPrimitive(type.wireName),
            "version" to JsonPrimitive(1),
            "payload" to payload
        )
    )

    private fun expenseCategory(
        name: String,
        amount: String,
        ratio: Float,
        color: String
    ): JsonObject = JsonObject(
        mapOf(
            "name" to JsonPrimitive(name),
            "amount" to JsonPrimitive(amount),
            "ratio" to JsonPrimitive(ratio),
            "color" to JsonPrimitive(color)
        )
    )
}
