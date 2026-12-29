package com.universal.messenger.ui.chat

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xxhdpi")
class MessageContextMenuEditTest {
    @get:Rule
    val rule = createComposeRule()

    private val intents = mutableListOf<ChatIntent>()

    private fun show(state: ChatUiState = rewindableChatState()) {
        rule.setContent {
            UniversalMessengerTheme {
                ChatIntegrationRoute(uiState = state, onIntent = { intents += it })
            }
        }
        rule.waitForIdle()
    }

    private fun actionsFor(text: String): List<String> {
        var node: SemanticsNode? = rule.onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode()
        while (node != null && node.config.getOrNull(SemanticsActions.CustomActions) == null) node = node.parent
        return node?.config?.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
    }

    private fun invoke(text: String, label: String) {
        var node: SemanticsNode? = rule.onNodeWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNode()
        while (node != null && node.config.getOrNull(SemanticsActions.CustomActions) == null) node = node.parent
        rule.runOnIdle { node!!.config[SemanticsActions.CustomActions].first { it.label == label }.action() }
        rule.waitForIdle()
    }

    @Test
    fun editOnlyOnLastUserBubbleAndRegenerateOnlyOnLastAgentBubble() {
        show()
        assertTrue("Edit message" in actionsFor("Summarise the rewind contract"))
        assertFalse("Edit message" in actionsFor("What changed in the gateway?"))
        assertTrue("Regenerate response" in actionsFor("Rewind removes your"))
        assertFalse("Regenerate response" in actionsFor("The gateway now resumes"))
        assertFalse("Delete message" in actionsFor("Rewind removes your"))
    }

    @Test
    fun nonNativeAgentOffersEditAsNewMessageWithoutRegenerate() {
        show(rewindableChatState(rewind = false))
        assertTrue("Edit as new message" in actionsFor("Summarise the rewind contract"))
        assertFalse("Regenerate response" in actionsFor("Rewind removes your"))
    }

    @Test
    fun streamingHidesDestructiveActions() {
        show(rewindableChatState().copy(isLoading = true))
        assertFalse("Edit message" in actionsFor("Summarise the rewind contract"))
        assertFalse("Regenerate response" in actionsFor("Rewind removes your"))
    }

    @Test
    fun editActionEmitsBeginEdit() {
        show()
        invoke("Summarise the rewind contract", "Edit message")
        assertEquals(listOf<ChatIntent>(ChatIntent.BeginEditMessage(3)), intents.filterIsInstance<ChatIntent.BeginEditMessage>())
    }

    @Test
    fun regenerateConfirmEmitsIntentAndCancelEmitsNothing() {
        show()
        invoke("Rewind removes your", "Regenerate response")
        rule.onNode(isDialog()).assertExistsCompat()
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        assertTrue(intents.none { it is ChatIntent.RegenerateResponse })

        invoke("Rewind removes your", "Regenerate response")
        rule.onNodeWithTag(ChatTestTags.RegenerateDialog).assertExistsCompat()
        rule.onNodeWithText("Regenerate").performClick()
        rule.waitForIdle()
        assertEquals(listOf(ChatIntent.RegenerateResponse(3, 4)), intents.filterIsInstance<ChatIntent.RegenerateResponse>())
    }

    @Test
    fun longPressMenuListsEditForTheLastUserMessage() {
        show()
        // Long-press the author label (outside the SelectionContainer, so no selection magnifier under Robolectric).
        rule.onAllNodesWithText("You")[1].performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText("Edit").assertExistsCompat()
        rule.onNodeWithText("Copy").assertExistsCompat()
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertExistsCompat() {
        assertExists()
    }
}
