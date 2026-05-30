package com.universal.messenger.ui.chat

import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBubbleLayoutTest {
    @Test
    fun `assistant text fills available bubble width to avoid intrinsic paragraph measurement`() {
        val policy = chatBubbleTextLayoutPolicy()

        assertTrue(policy.fillWeightedText)
    }
}
