package com.universal.messenger.ui.chat

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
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
class MessageContextMenuReadAloudTest {
    @get:Rule
    val rule = createComposeRule()

    private fun actionLabels(message: ChatMessageUi, speakingId: String? = null, onRead: (ChatMessageUi) -> Unit = {}): List<String> {
        rule.setContent {
            UniversalMessengerTheme {
                ChatBubble(
                    message = message,
                    onReadAloud = onRead,
                    speakingMessageId = speakingId,
                    onStopReading = {}
                )
            }
        }
        val node = rule.onRoot(useUnmergedTree = true).fetchSemanticsNode()
        fun collect(n: androidx.compose.ui.semantics.SemanticsNode): List<String> =
            n.config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label } +
                n.children.flatMap(::collect)
        return collect(node)
    }

    @Test
    fun assistantBubbleExposesReadAloudAction() {
        val labels = actionLabels(ChatMessageUi("agent-1", ChatMessageAuthor.Assistant, "Hello", "now"))
        assertTrue(labels.toString(), "Read aloud" in labels)
        assertTrue("Copy message" in labels)
    }

    @Test
    fun speakingBubbleOffersStopReading() {
        val labels = actionLabels(ChatMessageUi("agent-1", ChatMessageAuthor.Assistant, "Hello", "now"), speakingId = "agent-1")
        assertTrue("Stop reading" in labels)
        assertFalse("Read aloud" in labels)
    }

    @Test
    fun userBubbleDoesNotOfferReadAloud() {
        val labels = actionLabels(ChatMessageUi("user-1", ChatMessageAuthor.User, "Hi", "now"))
        assertFalse("Read aloud" in labels)
    }

    @Test
    fun readAloudActionInvokesCallback() {
        val read = mutableListOf<String>()
        actionLabels(ChatMessageUi("agent-7", ChatMessageAuthor.Assistant, "Hello", "now"), onRead = { read += it.id })
        val node = rule.onNodeWithText("Hello", useUnmergedTree = true).fetchSemanticsNode()
        var current: androidx.compose.ui.semantics.SemanticsNode? = node
        while (current != null && current.config.getOrNull(SemanticsActions.CustomActions) == null) current = current.parent
        current!!.config[SemanticsActions.CustomActions].first { it.label == "Read aloud" }.action()
        assertEquals(listOf("agent-7"), read)
    }
}
