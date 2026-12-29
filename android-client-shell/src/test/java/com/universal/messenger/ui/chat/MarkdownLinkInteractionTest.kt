package com.universal.messenger.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class MarkdownLinkInteractionTest {
    @get:Rule
    val rule = createComposeRule()

    private class RecordingUriHandler(private val fail: Boolean = false) : UriHandler {
        val opened = mutableListOf<String>()
        override fun openUri(uri: String) {
            if (fail) throw IllegalStateException("No activity")
            opened += uri
        }
    }

    private fun showAndClickLink(handler: UriHandler, onFailed: () -> Unit = {}) {
        val text = "Open [the site](https://example.com) please"
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                CompositionLocalProvider(LocalUriHandler provides handler) {
                    MarkdownMessageBody(
                        blocks = parseChatMarkdown(text),
                        contentColor = Color.Black,
                        isUser = false,
                        highlights = null,
                        onCopyCode = {},
                        onLinkOpenFailed = onFailed
                    )
                }
            }
        }
        val node = rule.onNodeWithText("Open the site please")
        val layouts = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val layout = layouts.single()
        val offset = "Open the".length
        val box = layout.getBoundingBox(offset)
        node.performTouchInput { click(Offset(box.center.x, box.center.y)) }
        rule.waitForIdle()
    }

    @Test
    fun clickingLinkOpensItThroughUriHandler() {
        val handler = RecordingUriHandler()
        showAndClickLink(handler)
        assertEquals(listOf("https://example.com"), handler.opened)
    }

    @Test
    fun failedOpenReportsInsteadOfCrashing() {
        var failed = false
        showAndClickLink(RecordingUriHandler(fail = true)) { failed = true }
        assertTrue(failed)
    }
}
