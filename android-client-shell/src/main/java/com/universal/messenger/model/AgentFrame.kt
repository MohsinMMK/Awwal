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
    val text: String,
    val runId: String? = null,
    val sessionId: String? = null,
    val messageId: String? = null,
    val remoteMessageId: String? = null,
    val delta: Boolean = true,
    val final: Boolean = false
)

@Serializable
data class ThoughtFramePayload(
    val state: String, // RUNNING, SUCCESS, FAILED; additive values are tolerated by UI state.
    val activity: String, // E.g., "Querying calendar..."
    val thought: String? = null, // Observable activity details, not hidden chain-of-thought.
    val connector: String? = null, // E.g., "google_workspace", "meta_business"
    val category: String? = null,
    val runId: String? = null,
    val eventId: String? = null,
    val remoteMessageId: String? = null,
    val toolName: String? = null,
    val status: String? = null,
    val durationMs: Long? = null,
    val timestampMillis: Long? = null,
    val metadata: JsonObject? = null
)

@Serializable
data class UiFramePayload(
    val cardId: String,
    val schema: JsonObject,
    val runId: String? = null,
    val source: String? = null,
    val capability: String? = null,
    val requiresApproval: Boolean = false
)

@Serializable
data class ActionFramePayload(
    val actionId: String,
    val status: String,
    val kind: String? = null,
    val runId: String? = null,
    val title: String? = null,
    val description: String? = null,
    val prompt: String? = null,
    val approvalId: String? = null,
    val choices: List<JsonObject> = emptyList(),
    val redactedCommand: String? = null,
    val payload: JsonObject? = null,
    val metadata: JsonObject? = null
)

/**
 * The approval trigger shared by the in-app approval UI, the T4 approval notification and the
 * gateway's `approval.requested` webhook (`kind == "approval_request"`, or a `PENDING` action).
 */
const val APPROVAL_REQUEST_KIND = "approval_request"

fun ActionFramePayload.isApprovalRequest(): Boolean = kind == APPROVAL_REQUEST_KIND || status == "PENDING"
