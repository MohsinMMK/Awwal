package com.universal.messenger.ui.chat

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.viewmodel.ChatMessage
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus

/** A native Hermes conversation where the last turn can be rewound (T3-F2 UI tests and screenshots). */
internal fun rewindableChatState(rewind: Boolean = true): ChatUiState = ChatUiState(
    initialContentLoaded = true,
    activeAgentId = "hermes",
    activeSessionId = "s1",
    gatewayConnectionStatus = GatewayConnectionStatus.Online,
    availableAgents = listOf(
        AgentEntity(
            gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
            agentId = "hermes",
            name = "Hermes",
            avatarUrl = "",
            description = "Native Hermes",
            endpoint = "http://localhost/hermes",
            runtimeCapabilitiesJson = """{"streaming":true,"sessions":true,"rewind":$rewind}"""
        )
    ),
    availableSessions = listOf(
        AgentSessionEntity(
            gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
            agentId = "hermes",
            sessionId = "s1",
            title = "Release plan",
            source = "awwal",
            isRemote = true,
            canDelete = false
        )
    ),
    messages = listOf(
        ChatMessage.User("What changed in the gateway?", messageId = 1, timestamp = 1_793_000_000_000L),
        ChatMessage.AgentText("The gateway now resumes streams.", timestamp = 1_793_000_010_000L, messageId = 2),
        ChatMessage.User("Summarise the rewind contract", messageId = 3, timestamp = 1_793_000_020_000L),
        ChatMessage.AgentText(
            "Rewind removes your **last turn** in Hermes, then sends the edited text.",
            timestamp = 1_793_000_030_000L,
            messageId = 4
        )
    )
)
