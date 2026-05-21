package com.universal.messenger.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
enum class FrameType {
    @SerialName("TEXT_FRAME") TEXT_FRAME,
    @SerialName("THOUGHT_FRAME") THOUGHT_FRAME,
    @SerialName("UI_FRAME") UI_FRAME,
    @SerialName("ACTION_FRAME") ACTION_FRAME
}

@Serializable
data class AgentFrame(
    val type: FrameType,
    val timestamp: String,
    val payload: JsonObject
)

@Serializable
data class TextFramePayload(
    val text: String
)

@Serializable
data class ThoughtFramePayload(
    val state: String, // RUNNING, SUCCESS, FAILED
    val activity: String, // E.g., "Querying calendar..."
    val thought: String? = null, // Mock activity details
    val connector: String? = null // E.g., "google_workspace", "meta_business"
)

@Serializable
data class UiFramePayload(
    val cardId: String,
    val schema: JsonObject
)

@Serializable
data class ActionFramePayload(
    val actionId: String,
    val status: String
)
