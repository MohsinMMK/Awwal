package com.universal.messenger.ui.states

import com.universal.messenger.model.StreamingState
import org.junit.Assert.assertEquals
import org.junit.Test

class RetryQueueBannerTest {
    @Test
    fun `retry queue summary names queued and failed counts`() {
        assertEquals(
            "2 queued · 1 failed",
            retryQueueSummary(queuedCount = 2, failedCount = 1)
        )
    }

    @Test
    fun `retry queue summary keeps singular message copy`() {
        assertEquals(
            "1 failed",
            retryQueueSummary(queuedCount = 0, failedCount = 1)
        )
    }

    @Test
    fun `stream error and queued delivery collapse into one recovery model`() {
        val recovery = chatRecoveryUi(
            error = StreamingState.Error("timeout", "partial"),
            queuedCount = 1,
            failedCount = 0
        )

        assertEquals("Connection interrupted", recovery?.headline)
        assertEquals("timeout · 1 queued", recovery?.supporting)
    }
}
