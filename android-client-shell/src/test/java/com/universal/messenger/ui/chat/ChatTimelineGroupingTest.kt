package com.universal.messenger.ui.chat

import com.universal.messenger.viewmodel.ChatMessage
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.RunPhaseUi
import com.universal.messenger.model.StreamingState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTimelineGroupingTest {
    @Test
    fun `consecutive same-author bubbles collapse repeated labels`() {
        val state = ChatUiState(
            messages = listOf(
                ChatMessage.User("First"),
                ChatMessage.User("Second"),
                ChatMessage.AgentText("Answer"),
                ChatMessage.AgentText("More")
            )
        )

        val bubbles = state.toChatShellState().timelineItems
            .filterIsInstance<ChatTimelineItem.Bubble>()
            .map { it.message }

        assertTrue(bubbles[0].showAuthorLabel)
        assertFalse(bubbles[1].showAuthorLabel)
        assertTrue(bubbles[2].showAuthorLabel)
        assertFalse(bubbles[3].showAuthorLabel)
    }

    @Test
    fun `run activity is inserted directly after its prompt`() {
        val items = listOf(
            ChatTimelineItem.Bubble(
                ChatMessageUi(
                    id = "user-7",
                    author = ChatMessageAuthor.User,
                    text = "Find the weather",
                    timestamp = "now",
                    messageId = 7
                )
            ),
            ChatTimelineItem.Bubble(
                ChatMessageUi(
                    id = "assistant-old",
                    author = ChatMessageAuthor.Assistant,
                    text = "Older reply",
                    timestamp = "now"
                )
            )
        )
        val ordered = items.withRunActivity(
            RunActivityUiState(
                stableId = "run-7",
                messageId = 7,
                phase = RunPhaseUi.RUNNING,
                headline = "Hermes is working",
                startedAt = 0,
                updatedAt = 0
            )
        )

        assertTrue(ordered[0] is ChatTimelineItem.Bubble)
        assertTrue(ordered[1] is ChatTimelineItem.RunActivity)
        assertTrue(ordered[2] is ChatTimelineItem.Bubble)
    }

    @Test
    fun `blank loading state never creates a transient assistant bubble`() {
        assertFalse(shouldRenderTransientResponse(StreamingState.Loading))
        assertTrue(shouldRenderTransientResponse(StreamingState.Streaming("Hello")))
        assertTrue(shouldRenderTransientResponse(StreamingState.Error("offline", "Partial")))
        assertTrue(shouldRenderTransientResponse(StreamingState.Stopped("Partial", upstreamStopConfirmed = true)))
        assertTrue(shouldRenderTransientResponse(StreamingState.Idle, restoredPartialResponse = "Restored"))
    }

    @Test
    fun `persisted assistant response prevents restored partial duplication`() {
        val items = listOf(
            ChatTimelineItem.Bubble(
                ChatMessageUi(
                    id = "user-4",
                    author = ChatMessageAuthor.User,
                    text = "Question",
                    timestamp = "now",
                    messageId = 4
                )
            ),
            ChatTimelineItem.Bubble(
                ChatMessageUi(
                    id = "assistant-4",
                    author = ChatMessageAuthor.Assistant,
                    text = "Partial answer",
                    timestamp = "now"
                )
            )
        )

        assertTrue(items.hasAssistantResponseAfterPrompt(4, "Partial answer"))
        assertFalse(items.hasAssistantResponseAfterPrompt(4, "Different answer"))
    }
}
