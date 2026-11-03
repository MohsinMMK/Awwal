package com.universal.messenger.ui.input

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ComposerTextStateTest {
    @get:Rule
    val rule = createComposeRule()

    /** Simulates `ChatViewModel` draft storage: published values are written straight back. */
    private class FakeDraftOwner {
        var text by mutableStateOf("")
        val published = mutableListOf<String>()
        fun onTextChange(value: String) {
            published += value
            text = value
        }
    }

    private fun setComposer(owner: FakeDraftOwner, onSend: (String) -> Unit = {}, commands: List<InputCommandChip> = emptyList()) {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                HermesInputBar(
                    placeholder = "Message Hermes…",
                    attachments = emptyList(),
                    text = owner.text,
                    onTextChange = owner::onTextChange,
                    onRemoveAttachment = {},
                    onSend = { text, _, _ -> onSend(text) },
                    actions = ComposerActionsUiState(commands)
                )
            }
        }
    }

    @Test
    fun typingReachesOnTextChange() {
        val owner = FakeDraftOwner()
        setComposer(owner)
        rule.onNodeWithTag(ChatTestTags.ComposerField).performTextInput("hello")
        rule.waitForIdle()
        assertEquals("hello", owner.text)
        assertEquals("hello", owner.published.last())
    }

    @Test
    fun externalTextUpdatesFieldWithoutEchoLoop() {
        val owner = FakeDraftOwner()
        setComposer(owner)
        rule.waitForIdle()
        owner.text = "Shared from another app"
        rule.waitForIdle()
        rule.onNodeWithText("Shared from another app").assertExists()
        // The inbound write is published once (snapshotFlow) and not re-applied in a loop.
        assertEquals(listOf("Shared from another app"), owner.published)
    }

    @Test
    fun laggingEchoesDoNotOverwriteNewerTyping() {
        val tracker = ComposerEchoTracker()
        tracker.recordPublished("a")
        tracker.recordPublished("ab")
        tracker.recordPublished("a")
        assertTrue(tracker.consumeEcho("a"))
        assertTrue(tracker.consumeEcho("ab"))
        assertTrue(tracker.consumeEcho("a"))
        assertFalse(tracker.consumeEcho("external"))
    }

    @Test
    fun sendClearsTextAndPublishesEmptyDraft() {
        val owner = FakeDraftOwner()
        val sent = mutableListOf<String>()
        setComposer(owner, onSend = { sent += it })
        rule.onNodeWithTag(ChatTestTags.ComposerField).performTextInput("  ship it  ")
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Send message").performClick()
        rule.waitForIdle()
        assertEquals(listOf("ship it"), sent)
        assertEquals("", owner.text)
        assertEquals("", owner.published.last())
    }

    @Test
    fun slashCommandAutoSelectsCommandChip() {
        val owner = FakeDraftOwner()
        val help = InputCommandChip(id = "help", label = "Help", prompt = "/help", slashName = "help")
        setComposer(owner, commands = listOf(help))
        rule.onNodeWithTag(ChatTestTags.ComposerField).performTextInput("/help")
        rule.waitForIdle()
        rule.onNodeWithText("Help").assertExists()
        rule.onNodeWithContentDescription("Clear selected action").assertExists()
    }

    @Test
    fun hoistedStateIsUsedWhenProvided() {
        val state = TextFieldState("seeded")
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                HermesInputBar(
                    placeholder = "Message",
                    attachments = emptyList(),
                    onRemoveAttachment = {},
                    onSend = { _, _, _ -> },
                    textFieldState = state
                )
            }
        }
        rule.onNodeWithText("seeded").assertExists()
        rule.onNodeWithTag(ChatTestTags.ComposerField).performTextInput(" more")
        rule.waitForIdle()
        assertEquals("seeded more", state.text.toString())
    }
}
