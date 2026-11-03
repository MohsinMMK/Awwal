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
