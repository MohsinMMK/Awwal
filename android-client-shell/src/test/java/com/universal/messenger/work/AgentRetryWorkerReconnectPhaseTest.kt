package com.universal.messenger.work

import org.junit.Assert.assertEquals
import org.junit.Test

/** A worker reconnect must not erase a pending approval (its frame is never replayed). */
class AgentRetryWorkerReconnectPhaseTest {
    @Test
    fun reconnectKeepsWaitingApproval() {
        assertEquals("WAITING_APPROVAL", reconnectPhase("WAITING_APPROVAL"))
    }

    @Test
    fun reconnectOtherwiseReportsRunning() {
        listOf("RUNNING", "SUBMITTING", "RECONNECTING").forEach {
            assertEquals("RUNNING", reconnectPhase(it))
        }
    }
}
