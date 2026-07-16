package com.universal.messenger.ui.input

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HermesInputBarInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun composerStaysVisibleAndEditableAboveImeWhileStreamingAtLargeFontScale() {
        var draft by mutableStateOf("")
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                UniversalMessengerTheme {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        HermesInputBar(
                            placeholder = "Message Hermes…",
                            attachments = emptyList(),
                            composerEnabled = true,
                            text = draft,
                            onTextChange = { draft = it },
                            onRemoveAttachment = {},
                            onSend = { _, _, _ -> },
                            isStreaming = true,
                            onStop = {},
                            agentName = "Hermes"
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("Draft your next message…").performClick().performTextInput("next question")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(ChatTestTags.Composer).assertIsDisplayed()
        composeRule.onNodeWithText("next question").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Stop response").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Open commands").assertIsNotDisplayed()
        val composerBottom = composeRule.onNodeWithTag(ChatTestTags.Composer).fetchSemanticsNode().boundsInRoot.bottom
        val rootBottom = composeRule.onRoot().fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(composerBottom <= rootBottom)
    }

    @Test
    fun commandMenuRemainsAvailableWhileStreamingAndContainsNoUnsupportedAttachments() {
        composeRule.setContent {
            UniversalMessengerTheme {
                HermesInputBar(
                    placeholder = "Message Hermes…",
                    attachments = emptyList(),
                    composerEnabled = true,
                    onRemoveAttachment = {},
                    onSend = { _, _, _ -> },
                    isStreaming = true,
                    onStop = {},
                    actions = ComposerActionsUiState(
                        commands = listOf(
                            InputCommandChip(
                                id = "status",
                                label = "/status",
                                prompt = "/status",
                                description = "Show agent status",
                                slashName = "status"
                            )
                        )
                    ),
                    agentName = "Hermes"
                )
            }
        }

        composeRule.onNodeWithContentDescription("Open commands").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Hermes commands").assertIsDisplayed()
        composeRule.onNodeWithText("/status").assertIsDisplayed()
        composeRule.onNodeWithText("Add photo").assertIsNotDisplayed()
        composeRule.onNodeWithText("Add document").assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription("Stop response").assertIsDisplayed()
    }
}
