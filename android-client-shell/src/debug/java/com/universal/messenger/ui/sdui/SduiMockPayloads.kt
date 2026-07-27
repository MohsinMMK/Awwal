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
