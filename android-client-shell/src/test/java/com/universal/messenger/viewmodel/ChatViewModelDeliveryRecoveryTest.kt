package com.universal.messenger.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatViewModelDeliveryRecoveryTest {
    @Test
    fun textFailuresRemainRetryable() {
        val recovery = failedSendRecoveryFor(hasAttachments = false)

        assertEquals("queued", recovery.deliveryStatus)
        assertEquals(1, recovery.retryIncrement)
        assertTrue(recovery.scheduleRetry)
        assertTrue(recovery.notifyQueued)
    }

    @Test
    fun attachmentFailuresDoNotScheduleTextOnlyRetry() {
        val recovery = failedSendRecoveryFor(hasAttachments = true)

        assertEquals("attachment_failed", recovery.deliveryStatus)
        assertEquals(0, recovery.retryIncrement)
        assertFalse(recovery.scheduleRetry)
        assertFalse(recovery.notifyQueued)
        assertEquals("Attachment upload failed. Reattach the media and send again.", recovery.userMessage)
    }
}
