package com.universal.messenger.screenshots

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.screenshots.ScreenshotSupport.saveScreenshot
import com.universal.messenger.ui.chat.ChatMessageAuthor
import com.universal.messenger.ui.chat.ChatMessageUi
import com.universal.messenger.ui.chat.ChatShell
import com.universal.messenger.ui.chat.ChatIntegrationRoute
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.chat.rewindableChatState
import com.universal.messenger.screenshots.ScreenshotSupport.saveNodeScreenshot
import com.universal.messenger.viewmodel.MessageEditMode
import com.universal.messenger.viewmodel.MessageEditSession
import com.universal.messenger.viewmodel.conversationDraftKey
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Robolectric renders of the T3 chat timeline features (Markdown, edit/regenerate, search). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xxhdpi")
class ChatTimelineFeaturesScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private val markdownMessages = listOf(
        ChatMessageUi(
            id = "user-1",
            author = ChatMessageAuthor.User,
            text = "Plan the release and link the docs: https://developer.android.com",
            timestamp = "09:41",
            messageId = 1
        ),
        ChatMessageUi(
            id = "agent-2",
            author = ChatMessageAuthor.Assistant,
            text = "# Release plan\n\n" +
                "1. **Build** the `apk` with *release* signing\n" +
                "2. Read [the docs](https://developer.android.com)\n" +
                "   - check ~~old~~ new lint rules\n" +
                "   - run the screenshot suite\n\n" +
                "> Hermes keeps history authoritative.\n\n" +
                "---\n\n" +
                "```bash\n./gradlew assembleRelease\n```",
            timestamp = "09:42",
            authorLabel = "Hermes",
            messageId = 2
        )
    )

    private fun show(dark: Boolean, fontScale: Float = 1f, content: @Composable () -> Unit) {
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale)) {
                UniversalMessengerTheme(darkTheme = dark) { content() }
            }
        }
        rule.waitForIdle()
    }

    @Composable
    private fun MarkdownChat() {
        ChatShell(
            activeAgentName = "Hermes",
            messages = markdownMessages,
            listState = rememberLazyListState()
        )
    }

    @Composable
    private fun EditableChat(editing: MessageEditSession? = null) {
        ChatIntegrationRoute(
            uiState = rewindableChatState().copy(
                editingMessage = editing,
                composerDrafts = if (editing != null) {
                    mapOf(conversationDraftKey("hermes", "s1") to editing.originalText)
                } else {
                    emptyMap()
                }
            ),
            onIntent = {}
        )
    }

    @Test fun editBannerLight() {
        show(dark = false) {
            EditableChat(MessageEditSession(3, "Summarise the rewind contract", MessageEditMode.Rewind, previousDraft = ""))
        }
        rule.onNodeWithTag(ChatTestTags.EditBanner).assertExists()
        rule.saveScreenshot("chat-edit-banner-light")
    }

    @Test fun editBannerSubmittingDark() {
        show(dark = true) {
            EditableChat(
                MessageEditSession(3, "Summarise the rewind contract", MessageEditMode.Rewind, "", isSubmitting = true)
            )
        }
        rule.saveScreenshot("chat-edit-banner-submitting-dark")
    }

    @Test fun regenerateDialogDark() {
        show(dark = true) { EditableChat() }
        var node: SemanticsNode? = rule.onNodeWithText("Rewind removes your", substring = true, useUnmergedTree = true)
            .fetchSemanticsNode()
        while (node != null && node.config.getOrNull(SemanticsActions.CustomActions) == null) node = node.parent
        rule.runOnIdle { node!!.config[SemanticsActions.CustomActions].first { it.label == "Regenerate response" }.action() }
        rule.onNode(isDialog()).assertExists()
        // Dialogs are separate windows: capture the dialog itself (best effort), then the main window.
        runCatching { rule.saveNodeScreenshot("chat-regenerate-dialog-dark", rule.onNode(isDialog())) }
        rule.saveScreenshot("chat-regenerate-dialog-dark-window")
    }

    @Test fun messageMenuLight() {
        show(dark = false) { EditableChat() }
        rule.onAllNodesWithText("You")[1].performTouchInput { longClick() }
        rule.onNodeWithText("Edit").assertExists()
        runCatching { rule.saveNodeScreenshot("chat-message-menu-light", rule.onNode(isPopup())) }
        rule.saveScreenshot("chat-message-menu-light-window")
    }

    @Test fun markdownLight() {
        show(dark = false) { MarkdownChat() }
        rule.saveScreenshot("chat-markdown-light")
    }

    @Test fun markdownDark() {
        show(dark = true) { MarkdownChat() }
        rule.saveScreenshot("chat-markdown-dark")
    }

    @Test fun markdownFontScale2() {
        show(dark = false, fontScale = 2f) { MarkdownChat() }
        rule.saveScreenshot("chat-markdown-fontscale2")
    }
}
