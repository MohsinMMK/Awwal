package com.universal.messenger.ui.chat

import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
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
class ChatMarkdownAnnotatedStringTest {
    @get:Rule
    val rule = createComposeRule()

    private val styles = markdownStyles(lightColorScheme(), Typography(), isUser = false, contentColor = Color.Black)

    private fun annotated(text: String): AnnotatedString =
        parseChatMarkdown(text).single().toAnnotatedString(styles, emptyList(), linkListener = null)

    @Test
    fun linkBecomesUrlAnnotationOverItsLabel() {
        val value = annotated("Read [docs](https://developer.android.com) now")
        val links = value.getLinkAnnotations(0, value.length)
        assertEquals(1, links.size)
        val url = links.single().item as LinkAnnotation.Url
        assertEquals("https://developer.android.com", url.url)
        assertEquals("docs", value.text.substring(links.single().start, links.single().end))
    }

    @Test
    fun unsafeLinkHasNoAnnotation() {
        val value = annotated("[x](javascript:alert(1))")
        assertEquals("x", value.text)
        assertTrue(value.getLinkAnnotations(0, value.length).isEmpty())
    }

    @Test
    fun boldItalicAndCodeSpansCoverTheirRanges() {
        val value = annotated("**Build** the *fast* `apk`")
        assertEquals("Build the fast apk", value.text)
        fun styleAt(start: Int, end: Int) = value.spanStyles.filter { it.start == start && it.end == end }.map { it.item }
        assertTrue(styleAt(0, 5).any { it.fontWeight == FontWeight.Bold })
        assertTrue(styleAt(10, 14).any { it.fontStyle == FontStyle.Italic })
        assertTrue(styleAt(15, 18).any { it.fontFamily == FontFamily.Monospace })
    }

    @Test
    fun highlightRangesAreAppliedAsSpanStyles() {
        val block = parseChatMarkdown("gateway and gateway").single()
        val value = block.toAnnotatedString(
            styles,
            listOf(HighlightRange(0, 7), HighlightRange(12, 19, isCurrent = true)),
            linkListener = null
        )
        assertTrue(value.spanStyles.any { it.start == 0 && it.end == 7 && it.item == styles.highlight })
        assertTrue(value.spanStyles.any { it.start == 12 && it.end == 19 && it.item == styles.currentHighlight })
    }

    @Test
    fun visibleTextEqualsAnnotatedTextOverACorpus() {
        val corpus = listOf(
            "# Plan\n\n1. **Build** the `apk`\n2. Read [docs](https://developer.android.com)\n\n> note",
            "- a\n  - b\n    - c\n      - d\n- e",
            "- a\n  second paragraph line\n\n  next para\n- b",
            "> quote\n> - with\n> - list\n>\n> tail",
            "Text with https://example.com/a), and <https://x.y> and ![alt](https://i)",
            "3) three\n4) four\n   - nested\n5) five",
            "***\n\n---",
            "```kotlin\nval x = 1\n```",
            "**bol", "snake_case", "*a **b** c*", "~~s~~", "\\*esc\\*", "<b>x</b>",
            "Line one\nLine two\nLine three"
        )
        corpus.forEach { sample ->
            parseChatMarkdown(sample).forEach { block ->
                assertEquals(sample, block.visibleText(), block.toAnnotatedString(styles, emptyList(), null).text)
            }
            parsePlainWithAutolinks(sample).forEach { block ->
                assertEquals(sample, block.visibleText(), block.toAnnotatedString(styles, emptyList(), null).text)
            }
        }
    }

    @Test
    fun headingIsExposedAsAccessibilityHeading() {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                MarkdownMessageBody(
                    blocks = parseChatMarkdown("# Plan\n\nBody text"),
                    contentColor = Color.Black,
                    isUser = false,
                    highlights = null,
                    onCopyCode = {}
                )
            }
        }
        rule.onNode(isHeading() and hasText("Plan")).assertExists()
        rule.onNodeWithText("Body text").assertExists()
    }
}
