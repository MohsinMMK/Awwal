package com.universal.messenger.ui

import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.RunPhaseUi
import org.junit.Assert.assertEquals
import org.junit.Test

class CognitivePipelineTest {
    @Test
    fun `run accessibility description uses headline phase and expansion state`() {
        val base = RunActivityUiState(
            stableId = "run-1",
            messageId = 1,
            phase = RunPhaseUi.RUNNING,
            headline = "Querying Hermes",
            startedAt = 0L,
            updatedAt = 0L
        )
        assertEquals(
            "running, details collapsed",
            runActivityA11yDescription(base, expanded = false)
        )
        assertEquals(
            "complete, details expanded",
            runActivityA11yDescription(
                base.copy(phase = RunPhaseUi.COMPLETED, headline = "Completed"),
                expanded = true
            )
        )
        assertEquals(
            "reconnecting, details collapsed",
            runActivityA11yDescription(
                base.copy(
                    phase = RunPhaseUi.RECONNECTING,
                    headline = "Connection interrupted — checking the same run"
                ),
                expanded = false
            )
        )
    }

    @Test
    fun `loader ownership moves from activity row to response cursor`() {
        assertEquals(true, runActivityShowsLoader(RunPhaseUi.RUNNING, hasVisibleReply = false, isPolling = true))
        assertEquals(false, runActivityShowsLoader(RunPhaseUi.RUNNING, hasVisibleReply = true, isPolling = true))
        assertEquals(true, runActivityShowsLoader(RunPhaseUi.RECONNECTING, hasVisibleReply = true, isPolling = true))
        assertEquals(false, runActivityShowsLoader(RunPhaseUi.RECONNECTING, hasVisibleReply = true, isPolling = false))
        assertEquals(false, runActivityShowsLoader(RunPhaseUi.COMPLETED, hasVisibleReply = false, isPolling = false))
    }
}
