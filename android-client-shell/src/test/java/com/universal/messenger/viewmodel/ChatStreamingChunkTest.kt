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
}
