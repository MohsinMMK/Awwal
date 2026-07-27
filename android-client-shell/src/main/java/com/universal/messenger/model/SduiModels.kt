package com.universal.messenger.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stable SDUI widget type names shared by the gateway and Compose renderer. */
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
    @SerialName("expense_chart") ExpenseChart("expense_chart");

    companion object {
        fun fromWireName(type: String?): SduiWidgetType? = entries.firstOrNull { it.wireName == type }
    }
}
