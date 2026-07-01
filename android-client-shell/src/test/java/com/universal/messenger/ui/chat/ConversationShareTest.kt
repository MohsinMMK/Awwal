package com.universal.messenger.ui.chat

import com.universal.messenger.viewmodel.ChatMessage
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationShareTest {
    @Test
    fun buildConversationShareTextIncludesAgentAndMessages() {
        val text = buildConversationShareText(
            agentName = "Hermes",
            messages = listOf(
                ChatMessage.User("hi"),
                ChatMessage.AgentText("Hello there")
            )
        )

        assertTrue(text.contains("Hermes"))
        assertTrue(text.contains("You: hi"))
        assertTrue(text.contains("Hermes: Hello there"))
    }
}