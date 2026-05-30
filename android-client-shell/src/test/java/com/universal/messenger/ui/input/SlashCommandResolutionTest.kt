package com.universal.messenger.ui.input

import com.universal.messenger.model.HermesCommandChips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlashCommandResolutionTest {
    @Test
    fun exactSlashCommandResolvesCommand() {
        val command = resolveSlashCommand("/help", HermesCommandChips)

        assertEquals("help", command?.slashName)
    }

    @Test
    fun partialSlashCommandResolvesFirstMatchingCommand() {
        val command = resolveSlashCommand("/h", HermesCommandChips)

        assertEquals("help", command?.slashName)
    }

    @Test
    fun normalMessageDoesNotResolveCommand() {
        val command = resolveSlashCommand("hello", HermesCommandChips)

        assertNull(command)
    }
}
