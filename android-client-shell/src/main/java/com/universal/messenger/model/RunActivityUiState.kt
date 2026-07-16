package com.universal.messenger.model

import androidx.compose.runtime.Immutable

@Immutable
enum class RunPhaseUi {
    SUBMITTING,
    RUNNING,
    WAITING_APPROVAL,
    RECONNECTING,
    COMPLETED,
    FAILED,
    STOPPED
}

@Immutable
data class RunStepUi(
    val stableId: String,
    val label: String,
    val detail: String? = null,
    val connector: String? = null,
    val category: String? = null,
    val toolName: String? = null,
    val state: String,
    val timestampMillis: Long? = null,
    val durationMs: Long? = null
)

@Immutable
data class RunActivityUiState(
    val stableId: String,
    val messageId: Int,
    val phase: RunPhaseUi,
    val headline: String,
    val startedAt: Long,
    val updatedAt: Long,
    val completedAt: Long? = null,
    val steps: List<RunStepUi> = emptyList(),
    val partialResponse: String = "",
    val error: String? = null
)

private fun ThoughtFramePayload.baseRunStepId(): String =
    listOf(runId, category, toolName, connector, activity)
        .joinToString(separator = "|") { it.orEmpty().trim().lowercase() }

internal fun ThoughtFramePayload.stableRunStepId(occurrence: Int = 0): String =
    eventId?.trim()?.takeIf { it.isNotEmpty() }
        ?: "${baseRunStepId()}|${timestampMillis ?: "occurrence-$occurrence"}"

internal fun ThoughtFramePayload.toRunStepUi(stableId: String = stableRunStepId()): RunStepUi = RunStepUi(
    stableId = stableId,
    label = activity.ifBlank { "Agent activity" },
    detail = thought?.takeIf { it.isNotBlank() },
    connector = connector?.takeIf { it.isNotBlank() },
    category = category?.takeIf { it.isNotBlank() },
    toolName = toolName?.takeIf { it.isNotBlank() },
    state = state,
    timestampMillis = timestampMillis,
    durationMs = durationMs
)

internal fun MutableList<ThoughtFramePayload>.upsertRunStep(step: ThoughtFramePayload) {
    val eventId = step.eventId?.trim()?.takeIf { it.isNotEmpty() }
    val existingIndex = when {
        eventId != null -> indexOfFirst { it.eventId?.trim() == eventId }
        step.state != "RUNNING" -> indexOfLast {
            it.baseRunStepId() == step.baseRunStepId() && it.state == "RUNNING"
        }
        step.timestampMillis != null -> indexOfFirst {
            it.timestampMillis == step.timestampMillis && it.baseRunStepId() == step.baseRunStepId()
        }
        else -> -1
    }
    if (existingIndex >= 0) {
        val originalTimestamp = this[existingIndex].timestampMillis
        this[existingIndex] = step.copy(timestampMillis = originalTimestamp ?: step.timestampMillis)
    } else if (lastOrNull()?.sameRunStepContent(step) != true) {
        add(step)
    }
}

private fun ThoughtFramePayload.sameRunStepContent(other: ThoughtFramePayload): Boolean =
    copy(timestampMillis = null) == other.copy(timestampMillis = null)
