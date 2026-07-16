package com.universal.messenger.viewmodel

import com.universal.messenger.db.AgentRunEntity
import com.universal.messenger.model.RunPhaseUi
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.model.upsertRunStep
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RunActivityMapperTest {
    @Test
    fun `maps persisted run and safely ignores malformed activity json`() {
        val state = runEntity(
            phase = "RECONNECTING",
            runId = "upstream-1",
            activityStepsJson = "not-json"
        ).toRunActivityUiState()

        requireNotNull(state)
        assertEquals(RunPhaseUi.RECONNECTING, state.phase)
        assertEquals("Connection interrupted — checking the same run", state.headline)
        assertEquals(emptyList<Any>(), state.steps)
    }

    @Test
    fun `suppresses failed run that was never accepted`() {
        assertNull(runEntity(phase = "FAILED", runId = null).toRunActivityUiState())
    }

    @Test
    fun `event id updates a step in place instead of duplicating it`() {
        val steps = mutableListOf<ThoughtFramePayload>()
        steps.upsertRunStep(
            ThoughtFramePayload(state = "RUNNING", activity = "Searching", eventId = "event-1")
        )
        steps.upsertRunStep(
            ThoughtFramePayload(state = "SUCCESS", activity = "Search complete", eventId = "event-1", durationMs = 42)
        )

        assertEquals(1, steps.size)
        assertEquals("SUCCESS", steps.single().state)
        assertEquals(42L, steps.single().durationMs)
    }

    @Test
    fun `fallback key deduplicates a retransmitted step`() {
        val steps = mutableListOf<ThoughtFramePayload>()
        val step = ThoughtFramePayload(
            state = "RUNNING",
            activity = "Using web search",
            category = "tool",
            toolName = "web_search",
            runId = "run-1"
        )
        steps.upsertRunStep(step)
        steps.upsertRunStep(step.copy(state = "SUCCESS", durationMs = 850))

        val state = runEntity(
            phase = "COMPLETED",
            runId = "run-1",
            activityStepsJson = Json.encodeToString(steps)
        ).toRunActivityUiState()
        requireNotNull(state)
        assertEquals(1, state.steps.size)
        assertEquals("SUCCESS", state.steps.single().state)
    }

    @Test
    fun `replayed running frame with a new receipt timestamp does not duplicate`() {
        val steps = mutableListOf<ThoughtFramePayload>()
        val step = ThoughtFramePayload(
            state = "RUNNING",
            activity = "Running terminal",
            toolName = "terminal",
            runId = "run-1",
            timestampMillis = 100
        )
        steps.upsertRunStep(step)
        steps.upsertRunStep(step.copy(timestampMillis = 200))
        steps.upsertRunStep(step.copy(state = "SUCCESS", timestampMillis = 300, durationMs = 42))

        assertEquals(1, steps.size)
        assertEquals(100L, steps.single().timestampMillis)
        assertEquals("SUCCESS", steps.single().state)
    }

    @Test
    fun `same tool can run again after its previous occurrence completes`() {
        val steps = mutableListOf<ThoughtFramePayload>()
        val first = ThoughtFramePayload(
            state = "RUNNING",
            activity = "Running terminal",
            toolName = "terminal",
            runId = "run-1",
            timestampMillis = 100
        )
        steps.upsertRunStep(first)
        steps.upsertRunStep(first.copy(state = "SUCCESS", timestampMillis = 150))
        steps.upsertRunStep(first.copy(timestampMillis = 200))

        assertEquals(2, steps.size)
    }

    @Test
    fun `sanitized approval survives agent run persistence`() {
        val pending = PendingActionApproval(
            action = "approval.respond",
            payload = mapOf("runId" to "run-1", "approvalId" to "approval-1", "decision" to "approve"),
            rejectPayload = mapOf("runId" to "run-1", "approvalId" to "approval-1", "decision" to "deny"),
            agentId = "hermes",
            sessionId = "default",
            requestedAt = 100,
            title = "Allow terminal?",
            description = "Hermes wants to run a command."
        )
        val steps = listOf(pending.toApprovalRunStep(runId = "run-1", timestamp = 100))
        val entity = runEntity(
            phase = "WAITING_APPROVAL",
            runId = "run-1",
            activityStepsJson = Json.encodeToString(steps)
        )

        assertEquals(pending, entity.toPendingApproval())
        assertEquals("WAITING_APPROVAL", entity.toRunActivityUiState()?.steps?.single()?.state)
    }

    private fun runEntity(
        phase: String,
        runId: String?,
        activityStepsJson: String = "[]"
    ) = AgentRunEntity(
        localRunId = "local-1",
        clientRequestId = "request-1",
        messageId = 7,
        gatewayConfigId = "gateway",
        agentId = "hermes",
        sessionId = "default",
        runId = runId,
        phase = phase,
        startedAt = 100,
        updatedAt = 200,
        completedAt = 200L.takeIf { phase in setOf("COMPLETED", "FAILED", "STOPPED") },
        currentActivity = "Hermes is working",
        activityStepsJson = activityStepsJson
    )
}
