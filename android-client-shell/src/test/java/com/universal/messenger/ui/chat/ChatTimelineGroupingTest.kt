package com.universal.messenger.ui.chat

import com.universal.messenger.viewmodel.ChatMessage
import com.universal.messenger.viewmodel.ChatUiState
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
}
