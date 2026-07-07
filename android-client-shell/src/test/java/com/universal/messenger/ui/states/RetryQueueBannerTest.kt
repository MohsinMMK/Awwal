package com.universal.messenger.ui.states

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
}
