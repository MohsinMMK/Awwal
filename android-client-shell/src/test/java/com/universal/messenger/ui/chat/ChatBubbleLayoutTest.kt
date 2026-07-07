package com.universal.messenger.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ChatBubbleLayoutTest {
    @Test
    fun `assistant text wraps to content width for cleaner conversation spacing`() {
        val policy = chatBubbleTextLayoutPolicy()

        assertFalse(policy.fillWeightedText)
    }

    @Test
    fun `polished chat text trims noisy spacing without collapsing paragraphs`() {
        val polished = polishedChatText("Hello   \n\n\nworld   ")

        assertEquals("Hello\n\nworld", polished)
    }

    @Test
    fun `fenced code blocks split into plain and copyable code segments`() {
        val segments = splitFencedCodeBlocks("Here:\n```kotlin\nval x = 1\n```\nDone")

        assertEquals(3, segments.size)
        assertEquals(MessageTextSegment.Plain("Here:"), segments[0])
        assertEquals(MessageTextSegment.Code("kotlin", "val x = 1", closed = true), segments[1])
        assertEquals(MessageTextSegment.Plain("Done"), segments[2])
    }

    @Test
    fun `unclosed streaming code block is not marked copyable`() {
        val segments = splitFencedCodeBlocks("```json\n{\"ok\": true}")

        assertEquals(listOf(MessageTextSegment.Code("json", "{\"ok\": true}", closed = false)), segments)
    }
}
