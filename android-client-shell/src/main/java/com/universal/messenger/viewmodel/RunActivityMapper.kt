package com.universal.messenger.viewmodel

import com.universal.messenger.db.AgentRunEntity
import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.RunPhaseUi
import com.universal.messenger.model.RunStepUi
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.model.stableRunStepId
import com.universal.messenger.model.toRunStepUi
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

internal fun AgentRunEntity.toRunActivityUiState(json: Json = Json): RunActivityUiState? {
    val uiPhase = runCatching { RunPhaseUi.valueOf(phase) }.getOrElse { RunPhaseUi.RUNNING }
    if (uiPhase == RunPhaseUi.FAILED && runId.isNullOrBlank()) return null

    val decodedSteps = runCatching {
        json.decodeFromString<List<ThoughtFramePayload>>(activityStepsJson)
    }.getOrDefault(emptyList())
    val stepsById = linkedMapOf<String, RunStepUi>()
    decodedSteps.forEachIndexed { index, step ->
        val stableId = step.stableRunStepId(index)
        stepsById[stableId] = step.toRunStepUi(stableId)
    }

    return RunActivityUiState(
        stableId = localRunId,
        messageId = messageId,
        phase = uiPhase,
        headline = runHeadline(uiPhase, currentActivity),
        startedAt = startedAt,
        updatedAt = updatedAt,
        completedAt = completedAt,
        steps = stepsById.values.toList(),
        partialResponse = partialResponse,
        error = terminalError?.takeIf { it.isNotBlank() }
    )
}

internal fun AgentRunEntity.toPendingApproval(json: Json = Json): PendingActionApproval? {
    if (phase != "WAITING_APPROVAL") return null
    val steps = runCatching {
        json.decodeFromString<List<ThoughtFramePayload>>(activityStepsJson)
    }.getOrDefault(emptyList())
    return steps.restoredPendingApproval()
}

private fun runHeadline(phase: RunPhaseUi, currentActivity: String?): String = when (phase) {
    RunPhaseUi.SUBMITTING -> "Submitting to Hermes"
    RunPhaseUi.RUNNING -> currentActivity?.takeIf { it.isNotBlank() } ?: "Hermes is working"
    RunPhaseUi.WAITING_APPROVAL -> currentActivity?.takeIf { it.isNotBlank() } ?: "Waiting for approval"
    RunPhaseUi.RECONNECTING -> "Connection interrupted — checking the same run"
    RunPhaseUi.COMPLETED -> "Completed"
    RunPhaseUi.FAILED -> currentActivity?.takeIf { it.isNotBlank() } ?: "Hermes run failed"
    RunPhaseUi.STOPPED -> "Response stopped"
}

internal fun RunActivityUiState?.forActivityPresentationComparison(): RunActivityUiState? =
    this?.copy(
        updatedAt = 0L,
        partialResponse = if (phase in setOf(
                RunPhaseUi.RECONNECTING,
                RunPhaseUi.COMPLETED,
                RunPhaseUi.FAILED,
                RunPhaseUi.STOPPED
            )
        ) {
            partialResponse
        } else {
            ""
        }
    )
