package com.universal.messenger.screenshots

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.junit4.v2.createComposeRule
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
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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

    // A link whose label names another host renders the label as text and the real destination as the link.
    private val deceptiveLinkMessages = listOf(
        ChatMessageUi(
            id = "agent-1",
            author = ChatMessageAuthor.Assistant,
            text = "Sign in at [https://accounts.example.com/signin](https://login.evil.example/session) " +
                "or read [the docs](https://developer.android.com).",
            timestamp = "09:42",
            authorLabel = "Hermes",
            messageId = 1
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

    private val searchMessages = listOf(
        ChatMessageUi("user-1", ChatMessageAuthor.User, "Is the gateway healthy?", "09:00", messageId = 1),
        ChatMessageUi(
            "agent-2", ChatMessageAuthor.Assistant,
            "The **gateway** is healthy. Gateway RPC answered in 42 ms.\n\n- bridges: 2\n- uptime: 3 days",
            "09:01", authorLabel = "Hermes", messageId = 2
        ),
        ChatMessageUi("user-3", ChatMessageAuthor.User, "And the database?", "09:02", messageId = 3),
        ChatMessageUi("agent-4", ChatMessageAuthor.Assistant, "Database replicas are in sync.", "09:03", authorLabel = "Hermes", messageId = 4)
    )

    private fun searchFor(query: String) {
        rule.onNodeWithTag(ChatTestTags.SearchAction).performClick()
        rule.waitForIdle()
        rule.onNode(isFocused() and hasSetTextAction()).performTextInput(query)
        rule.mainClock.advanceTimeBy(500)
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasTestTag(ChatTestTags.SearchResults)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Composable
    private fun SearchChat() {
        ChatShell(
            activeAgentName = "Hermes",
            messages = searchMessages,
            listState = rememberLazyListState(),
            searchEnabled = true
        )
    }

    private fun resultsScreenshot(name: String) {
        // The expanded full-screen bar is a dialog window: capture it (best effort) plus the main window.
        runCatching { rule.saveNodeScreenshot(name, rule.onNode(isDialog())) }
        rule.saveScreenshot("$name-window")
    }

    @Test fun searchResultsLight() {
        show(dark = false) { SearchChat() }
        searchFor("gateway")
        resultsScreenshot("chat-search-results-light")
    }

    @Test fun searchResultsDark() {
        show(dark = true) { SearchChat() }
        searchFor("gateway")
        resultsScreenshot("chat-search-results-dark")
    }

    @Test fun searchFindLight() {
        show(dark = false) { SearchChat() }
        searchFor("gateway")
        rule.onNode(hasText("Is the gateway healthy?") and hasClickAction()).performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        rule.onNodeWithTag(ChatTestTags.SearchNext).performClick()
        rule.saveScreenshot("chat-search-find-light")
    }

    @Test fun searchFontScale2() {
        show(dark = false, fontScale = 2f) { SearchChat() }
        searchFor("gateway")
        rule.onNode(hasText("Is the gateway healthy?") and hasClickAction()).performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        rule.saveScreenshot("chat-search-fontscale2")
    }

    @Test fun markdownLight() {
        show(dark = false) { MarkdownChat() }
        rule.saveScreenshot("chat-markdown-light")
    }

    @Test fun markdownDark() {
        show(dark = true) { MarkdownChat() }
        rule.saveScreenshot("chat-markdown-dark")
    }

    @Test fun markdownDeceptiveLinkDark() {
        show(dark = true) {
            ChatShell(activeAgentName = "Hermes", messages = deceptiveLinkMessages, listState = rememberLazyListState())
        }
        rule.saveScreenshot("chat-markdown-deceptive-link-dark")
    }

    @Test fun markdownFontScale2() {
        show(dark = false, fontScale = 2f) { MarkdownChat() }
        rule.saveScreenshot("chat-markdown-fontscale2")
    }
}
