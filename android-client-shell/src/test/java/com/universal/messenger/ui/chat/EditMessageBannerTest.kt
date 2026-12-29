package com.universal.messenger.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.MessageEditMode
import com.universal.messenger.viewmodel.MessageEditSession
import com.universal.messenger.viewmodel.conversationDraftKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class EditMessageBannerTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val intents = mutableListOf<ChatIntent>()

    private fun show(mode: MessageEditMode = MessageEditMode.Rewind, submitting: Boolean = false) {
        val editing = MessageEditSession(3, "Summarise the rewind contract", mode, previousDraft = "", isSubmitting = submitting)
        var state by mutableStateOf(
            rewindableChatState().copy(
                editingMessage = editing,
                composerDrafts = mapOf(conversationDraftKey("hermes", "s1") to "Summarise the rewind contract, briefly")
            )
        )
        rule.setContent {
            UniversalMessengerTheme {
                ChatIntegrationRoute(
                    uiState = state,
                    onIntent = { intent ->
                        intents += intent
                        if (intent is ChatIntent.UpdateComposerDraft) {
                            state = state.copy(
                                composerDrafts = state.composerDrafts + (conversationDraftKey(intent.agentId, intent.sessionId) to intent.text)
                            )
                        }
                    }
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun bannerIsAPoliteLiveRegion() {
        show()
        rule.onNodeWithTag(ChatTestTags.EditBanner)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        rule.onNodeWithText("Editing message").assertExists()
    }

    @Test
    fun closeButtonCancelsEditing() {
        show()
        rule.onNodeWithContentDescription("Cancel editing").performClick()
        rule.waitForIdle()
        assertTrue(ChatIntent.CancelEditMessage in intents)
    }

    @Test
    fun backCancelsEditingBeforeTheRoutePops() {
        show()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(listOf(ChatIntent.CancelEditMessage), intents.filter { it == ChatIntent.CancelEditMessage })
        assertTrue(!rule.activity.isFinishing)
    }

    @Test
    fun submittingShowsProgressInsteadOfClose() {
        show(submitting = true)
        rule.onNodeWithContentDescription("Updating conversation").assertExists()
        rule.onNodeWithContentDescription("Cancel editing").assertDoesNotExist()
    }

    @Test
    fun rewindSendAsksForConfirmationThenSubmits() {
        show()
        rule.onNodeWithContentDescription("Send message").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(ChatTestTags.ReplaceDialog).assertExists()
        assertTrue(intents.none { it is ChatIntent.SubmitEditedMessage })

        rule.onNodeWithText("Replace and send").performClick()
        rule.waitForIdle()
        assertEquals(
            listOf(ChatIntent.SubmitEditedMessage("Summarise the rewind contract, briefly")),
            intents.filterIsInstance<ChatIntent.SubmitEditedMessage>()
        )
    }

    @Test
    fun keepEditingGivesTheTextBack() {
        show()
        rule.onNodeWithContentDescription("Send message").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Keep editing").performClick()
        rule.waitForIdle()
        assertTrue(intents.none { it is ChatIntent.SubmitEditedMessage })
        val last = intents.filterIsInstance<ChatIntent.UpdateComposerDraft>().last()
        assertEquals("Summarise the rewind contract, briefly", last.text)
    }

    @Test
    fun copyModeSubmitsWithoutConfirmation() {
        show(mode = MessageEditMode.CopyToComposer)
        rule.onNodeWithText("Earlier messages stay in this conversation.").assertExists()
        rule.onNodeWithContentDescription("Send message").performClick()
        rule.waitForIdle()
        assertEquals(1, intents.filterIsInstance<ChatIntent.SubmitEditedMessage>().size)
    }
}
