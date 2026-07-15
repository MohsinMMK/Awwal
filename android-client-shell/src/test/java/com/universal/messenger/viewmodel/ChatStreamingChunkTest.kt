package com.universal.messenger.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatStreamingChunkTest {
    @Test
    fun textFrameChunksAppendRawWithoutInsertedSpaces() {
        val buffer = StringBuilder()

        appendTextFrameChunk(buffer, "Hel")
        val text = appendTextFrameChunk(buffer, "lo")

        assertEquals("Hello", text)
    }

    @Test
    fun twentyThousandCharacterResponseRemainsExact() {
        val buffer = StringBuilder()
        repeat(2_000) { appendTextFrameChunk(buffer, "0123456789") }

        assertEquals(20_000, buffer.length)
        assertEquals("0123456789", buffer.substring(19_990))
    }
}
