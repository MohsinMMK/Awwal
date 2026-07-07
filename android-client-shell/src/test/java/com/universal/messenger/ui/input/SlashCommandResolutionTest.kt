package com.universal.messenger.ui.input

import com.universal.messenger.model.InputCommandChip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlashCommandResolutionTest {
    @Test
    fun exactSlashCommandResolvesCommand() {
        val command = resolveSlashCommand("/help", testCommands)

        assertEquals("help", command?.slashName)
    }

    @Test
    fun partialSlashCommandDoesNotAutoResolveCommand() {
        val command = resolveSlashCommand("/h", testCommands)

        assertNull(command)
    }

    @Test
    fun normalMessageDoesNotResolveCommand() {
        val command = resolveSlashCommand("hello", testCommands)

        assertNull(command)
    }

    @Test
    fun slashCommandDoesNotFallBackWhenAgentExposesNoCommands() {
        val command = resolveSlashCommand("/help", emptyList())

        assertNull(command)
    }
}

private val testCommands = listOf(
    InputCommandChip(
        id = "slash_help",
        label = "/help",
        prompt = "/help",
        description = "Show this agent's commands",
        slashName = "help"
    ),
    InputCommandChip(
        id = "slash_status",
        label = "/status",
        prompt = "/status",
        description = "Show current agent status",
        slashName = "status"
    )
)
