package com.universal.messenger.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class CommandPaletteTest {
    @Test
    fun buildSlashCommandTextIncludesArgs() {
        val text = buildSlashCommandText(
            commandName = "summarize",
            args = mapOf("topic" to "budget"),
            freeform = ""
        )

        assertEquals("/summarize topic=budget", text)
    }
}