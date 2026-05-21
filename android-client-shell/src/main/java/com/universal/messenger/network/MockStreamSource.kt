package com.universal.messenger.network

import com.universal.messenger.model.AgentFrame
import com.universal.messenger.model.FrameType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

interface StreamSource {
    fun stream(prompt: String): Flow<AgentFrame>
}

class MockStreamSource(
    private val firstDelayMs: Long = 120L,
    private val frameDelayMs: Long = 60L,
    private val clock: () -> String = { "mock-stream" }
) : StreamSource {
    override fun stream(prompt: String): Flow<AgentFrame> = flow {
        val frames = framesFor(prompt)
        frames.forEachIndexed { index, frame ->
            delay(if (index == 0) firstDelayMs else frameDelayMs)
            emit(frame)
        }
    }

    fun framesFor(prompt: String): List<AgentFrame> {
        val normalized = prompt.lowercase()
        return when {
            "flight" in normalized || "itinerary" in normalized || "schedule" in normalized -> itineraryFrames()
            "email" in normalized || "receipt" in normalized -> gmailFrames()
            "budget" in normalized || "expense" in normalized -> expenseFrames()
            else -> genericFrames()
        }
    }

    private fun itineraryFrames(): List<AgentFrame> = listOf(
        thoughtFrame("RUNNING", "Checking route context", "Choosing deterministic JFK to LAX preview route.", "mock_travel"),
        textFrame("Scanning routes now — found nonstop JFK to LAX options."),
        thoughtFrame("SUCCESS", "Generating Route Map", "Prepared mock map itinerary widget with TP-009 envelope.", "mock_travel"),
        uiFrame("map_itinerary_mock", itinerarySchema())
    )

    private fun gmailFrames(): List<AgentFrame> = listOf(
        thoughtFrame("RUNNING", "Syncing Workspace Gmail", "Scanning local mock receipt threads.", "mock_workspace"),
        textFrame("Searching inbox — matching receipt threads and follow-up actions."),
        thoughtFrame("SUCCESS", "Syncing Workspace Gmail", "Prepared mock Gmail list widget.", "mock_workspace"),
        uiFrame("gmail_list_mock", gmailSchema())
    )

    private fun expenseFrames(): List<AgentFrame> = listOf(
        thoughtFrame("RUNNING", "Aggregating Expenses", "Reading mock travel ledger categories.", "mock_analytics"),
        textFrame("Reading expense context — streaming category totals and variance flags."),
        thoughtFrame("SUCCESS", "Aggregating Expenses", "Prepared deterministic expense chart widget.", "mock_analytics"),
        uiFrame("expense_chart_mock", expenseSchema())
    )

    private fun genericFrames(): List<AgentFrame> = listOf(
        thoughtFrame("RUNNING", "Gathering Context", "Ranking likely actions from local mock context.", "mock_core"),
        textFrame("Working on it — gathering context and drafting concise next steps for Hermes."),
        thoughtFrame("SUCCESS", "Gathering Context", "Local mock stream complete.", "mock_core")
    )

    private fun textFrame(text: String) = AgentFrame(
        type = FrameType.TEXT_FRAME,
        timestamp = clock(),
        payload = JsonObject(mapOf("text" to JsonPrimitive(text)))
    )

    private fun thoughtFrame(
        state: String,
        activity: String,
        thought: String,
        connector: String
    ) = AgentFrame(
        type = FrameType.THOUGHT_FRAME,
        timestamp = clock(),
        payload = JsonObject(
            mapOf(
                "state" to JsonPrimitive(state),
                "activity" to JsonPrimitive(activity),
                "thought" to JsonPrimitive(thought),
                "connector" to JsonPrimitive(connector)
            )
        )
    )

    private fun uiFrame(cardId: String, schema: JsonObject) = AgentFrame(
        type = FrameType.UI_FRAME,
        timestamp = clock(),
        payload = JsonObject(
            mapOf(
                "cardId" to JsonPrimitive(cardId),
                "schema" to schema
            )
        )
    )

    private fun widget(type: String, payload: JsonObject): JsonObject = JsonObject(
        mapOf(
            "type" to JsonPrimitive(type),
            "version" to JsonPrimitive(1),
            "payload" to payload
        )
    )

    private fun itinerarySchema(): JsonObject = widget(
        "map_itinerary",
        JsonObject(
            mapOf(
                "origin" to JsonPrimitive("JFK"),
                "destination" to JsonPrimitive("LAX"),
                "duration" to JsonPrimitive("6h 15m")
            )
        )
    )

    private fun gmailSchema(): JsonObject = widget(
        "gmail_list",
        JsonObject(
            mapOf(
                "emails" to JsonArray(
                    listOf(
                        JsonObject(
                            mapOf(
                                "sender" to JsonPrimitive("Avery Quinn"),
                                "avatar" to JsonPrimitive("AQ"),
                                "avatarColor" to JsonPrimitive("#2563EB"),
                                "subject" to JsonPrimitive("Receipt ready for expense review"),
                                "snippet" to JsonPrimitive("Hotel receipt tagged for OCR extraction."),
                                "date" to JsonPrimitive("09:42")
                            )
                        )
                    )
                )
            )
        )
    )

    private fun expenseSchema(): JsonObject = widget(
        "expense_chart",
        JsonObject(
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

    private fun expenseCategory(name: String, amount: String, ratio: Float, color: String): JsonObject = JsonObject(
        mapOf(
            "name" to JsonPrimitive(name),
            "amount" to JsonPrimitive(amount),
            "ratio" to JsonPrimitive(ratio),
            "color" to JsonPrimitive(color)
        )
    )
}
