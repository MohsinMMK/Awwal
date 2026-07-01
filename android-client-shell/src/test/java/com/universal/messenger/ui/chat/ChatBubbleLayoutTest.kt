package com.universal.messenger.ui.chat

import org.junit.Assert.assertFalse
import org.junit.Test

class ChatBubbleLayoutTest {
    @Test
    fun `assistant text wraps to content width for cleaner conversation spacing`() {
        val policy = chatBubbleTextLayoutPolicy()

        assertFalse(policy.fillWeightedText)
    }
}
