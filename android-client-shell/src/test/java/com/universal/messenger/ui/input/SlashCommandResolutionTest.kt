package com.universal.messenger.ui.input

import com.universal.messenger.model.InputCommandChip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun gatewayAliasResolvesToCanonicalCommand() {
        val command = resolveSlashCommand(
            "/resume",
            testCommands + InputCommandChip(
                id = "slash_sessions",
                label = "/sessions",
                prompt = "/sessions",
                slashName = "sessions",
                aliases = listOf("resume"),
                surface = "session_picker"
            )
        )

        assertEquals("sessions", command?.slashName)
        assertEquals("session_picker", command?.surface)
    }

    @Test
    fun slashCommandDoesNotFallBackWhenAgentExposesNoCommands() {
        val command = resolveSlashCommand("/help", emptyList())

        assertNull(command)
    }

    @Test
    fun unavailableCommandIsHiddenFromMenuButStillResolvesForExplanation() {
        val unavailable = InputCommandChip(
            id = "slash_logs",
            label = "/logs",
            prompt = "/logs",
            description = "Available only in Hermes Desktop or the terminal.",
            slashName = "logs",
            surface = "unavailable"
        )
        val actions = ComposerActionsUiState(testCommands + unavailable)

        assertTrue(actions.visibleCommands.none { it.slashName == "logs" })
        assertEquals("unavailable", resolveSlashCommand("/logs", actions.commands)?.surface)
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
