package com.universal.messenger.ui.input

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class HermesInputBarFormattingTest {
    @get:Rule
    val rule = createComposeRule()

    private fun setComposer(state: TextFieldState, enabled: Boolean = true) {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                HermesInputBar(
                    placeholder = "Message Hermes…",
                    attachments = emptyList(),
                    composerEnabled = enabled,
                    onRemoveAttachment = {},
                    onSend = { _, _, _ -> },
                    textFieldState = state
                )
            }
        }
    }

    private fun stateDescriptionOf(label: String): String? =
        rule.onNodeWithContentDescription(label).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.StateDescription)

    @Test
    fun toolbarHiddenUntilFieldFocused() {
        setComposer(TextFieldState("Ship today"))
        rule.onNodeWithTag(ChatTestTags.FormattingToolbar).assertDoesNotExist()
        rule.onNodeWithTag(ChatTestTags.ComposerField).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(ChatTestTags.FormattingToolbar).assertExists()
        listOf("Bold", "Italic", "Inline code", "Bulleted list", "Insert link").forEach {
            rule.onNodeWithContentDescription(it).assertExists()
        }
        // Toolbar is above the field so its actions come first in traversal order.
        val toolbarTop = rule.onNodeWithTag(ChatTestTags.FormattingToolbar).fetchSemanticsNode().boundsInRoot.top
        val fieldTop = rule.onNodeWithTag(ChatTestTags.ComposerField).fetchSemanticsNode().boundsInRoot.top
        assertTrue(toolbarTop < fieldTop)
    }

    @Test
    fun toolbarNotShownWhenComposerDisabled() {
        setComposer(TextFieldState("x"), enabled = false)
        rule.onNodeWithTag(ChatTestTags.ComposerField).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(ChatTestTags.FormattingToolbar).assertDoesNotExist()
    }

    @Test
    fun boldWrapsSelectionAndToggleStateFlips() {
        val state = TextFieldState("Ship today")
        setComposer(state)
        rule.onNodeWithTag(ChatTestTags.ComposerField).performClick()
        rule.onNodeWithTag(ChatTestTags.ComposerField).performTextInputSelection(TextRange(5, 10))
        rule.waitForIdle()
        assertEquals("Not applied", stateDescriptionOf("Bold"))

        rule.onNodeWithContentDescription("Bold").performClick()
        rule.waitForIdle()
        assertEquals("Ship **today**", state.text.toString())
        assertEquals(TextRange(7, 12), state.selection)
        assertEquals("Applied", stateDescriptionOf("Bold"))

        rule.onNodeWithContentDescription("Bold").performClick()
        rule.waitForIdle()
        assertEquals("Ship today", state.text.toString())
        assertEquals("Not applied", stateDescriptionOf("Bold"))
    }

    @Test
    fun bulletedListPrefixesLine() {
        val state = TextFieldState("item")
        setComposer(state)
        rule.onNodeWithTag(ChatTestTags.ComposerField).performClick()
        rule.onNodeWithContentDescription("Bulleted list").performClick()
        rule.waitForIdle()
        assertEquals("- item", state.text.toString())
    }

    @Test
    fun insertLinkDialogValidatesUrlAndInserts() {
        val state = TextFieldState("read docs")
        setComposer(state)
        rule.onNodeWithTag(ChatTestTags.ComposerField).performClick()
        rule.onNodeWithTag(ChatTestTags.ComposerField).performTextInputSelection(TextRange(5, 9))
        rule.onNodeWithContentDescription("Insert link").performClick()
        rule.waitForIdle()

        rule.onNode(isDialog()).assertExists()
        rule.onNodeWithTag(ComposerFormattingTestTags.LinkLabel).assert(hasText("docs"))
        rule.onNodeWithText("Insert").assertIsNotEnabled()

        rule.onNodeWithTag(ComposerFormattingTestTags.LinkUrl).performTextInput("ftp://x")
        rule.waitForIdle()
        rule.onNodeWithText("Insert").assertIsNotEnabled()
        rule.onNodeWithText("Enter an http or https link").assertExists()

        rule.onNodeWithTag(ComposerFormattingTestTags.LinkUrl).performTextReplacement("https://example.com")
        rule.waitForIdle()
        rule.onNodeWithText("Insert").assertIsEnabled().performClick()
        rule.waitForIdle()
        rule.onNode(isDialog()).assertDoesNotExist()
        assertEquals("read [docs](https://example.com)", state.text.toString())
    }
}
