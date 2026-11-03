package com.universal.messenger.viewmodel

import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.model.StreamingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LastTurnEditStateTest {
    private fun agent(rewind: Boolean) = AgentEntity(
        gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
        agentId = "hermes",
        name = "Hermes",
        avatarUrl = "",
        description = "",
        endpoint = "http://localhost/hermes",
        runtimeCapabilitiesJson = """{"streaming":true,"sessions":true,"rewind":$rewind}"""
    )

    private fun session(isRemote: Boolean) = AgentSessionEntity(
        gatewayConfigId = TEST_GATEWAY_CONFIG_ID,
        agentId = "hermes",
        sessionId = "s1",
        title = "Chat",
        summary = "",
        status = "active",
        createdAt = 0L,
        lastActivityAt = 0L,
        isRemote = isRemote
    )

    private fun state(
        messages: List<ChatMessage>,
        rewind: Boolean = true,
        isRemote: Boolean = true,
        streamingState: StreamingState = StreamingState.Idle,
        isLoading: Boolean = false,
        gateway: GatewayConnectionStatus = GatewayConnectionStatus.Online
    ) = ChatUiState(
        messages = messages,
        activeAgentId = "hermes",
        activeSessionId = "s1",
        availableAgents = listOf(agent(rewind)),
        availableSessions = listOf(session(isRemote)),
        streamingState = streamingState,
        isLoading = isLoading,
        gatewayConnectionStatus = gateway
    )

    private val turn = listOf(
        ChatMessage.User("first", messageId = 1, timestamp = 1),
        ChatMessage.AgentText("reply one", timestamp = 2, messageId = 2),
        ChatMessage.User("second", messageId = 3, timestamp = 3),
        ChatMessage.AgentText("reply two", timestamp = 4, messageId = 4)
    )

    @Test
    fun nativeHermesSessionWithRewindTargetsTheLastTurn() {
        assertEquals(LastTurnEditState(3, 4, MessageEditMode.Rewind), computeLastTurnEdit(state(turn)))
    }

    @Test
    fun rewindWithoutAReplyStillAllowsEdit() {
        assertEquals(
            LastTurnEditState(3, null, MessageEditMode.Rewind),
            computeLastTurnEdit(state(turn.dropLast(1)))
        )
    }

    @Test
    fun sendCooldownHidesRegenerateButKeepsEdit() {
        val cooling = state(turn).copy(
            sendCooldown = com.universal.messenger.model.SendCooldownUi(
                reason = com.universal.messenger.prefs.GatewayCooldown.Reason.RATE_LIMITED,
                totalMillis = 60_000L,
                remainingMillis = 30_000L
            )
        )
        assertEquals(LastTurnEditState(3, null, MessageEditMode.Rewind), computeLastTurnEdit(cooling))
    }

    @Test
    fun missingCapabilityOrLocalSessionFallsBackToCopy() {
        assertEquals(MessageEditMode.CopyToComposer, computeLastTurnEdit(state(turn, rewind = false))?.mode)
        assertEquals(MessageEditMode.CopyToComposer, computeLastTurnEdit(state(turn, isRemote = false))?.mode)
        assertEquals(
            MessageEditMode.CopyToComposer,
            computeLastTurnEdit(state(turn, gateway = GatewayConnectionStatus.Offline))?.mode
        )
        assertNull(computeLastTurnEdit(state(turn, rewind = false))?.agentMessageId)
    }

    @Test
    fun streamingOrLoadingHidesEverything() {
        assertNull(computeLastTurnEdit(state(turn, streamingState = StreamingState.Loading)))
        assertNull(computeLastTurnEdit(state(turn, isLoading = true)))
    }

    @Test
    fun failedOrQueuedNewestUserRowIsLocalUndelivered() {
        val failed = turn + ChatMessage.User("third", messageId = 5, deliveryStatus = "failed", timestamp = 5)
        assertEquals(LastTurnEditState(5, null, MessageEditMode.LocalUndelivered), computeLastTurnEdit(state(failed)))
        val queued = turn + ChatMessage.User("third", messageId = 5, deliveryStatus = "queued", timestamp = 5)
        assertEquals(MessageEditMode.LocalUndelivered, computeLastTurnEdit(state(queued, rewind = false))?.mode)
    }

    @Test
    fun inFlightOrUnpersistedRowsAreNotEditable() {
        assertNull(computeLastTurnEdit(state(turn + ChatMessage.User("x", messageId = 5, deliveryStatus = "sending"))))
        assertNull(computeLastTurnEdit(state(listOf(ChatMessage.User("optimistic")))))
        assertNull(computeLastTurnEdit(state(emptyList())))
    }

    @Test
    fun onlyTheNewestUserRowAndTheReplyAfterItAreTargeted() {
        val withNotice = turn + ChatMessage.AgentText("command notice", timestamp = 5, messageId = 6)
        assertEquals(LastTurnEditState(3, 6, MessageEditMode.Rewind), computeLastTurnEdit(state(withNotice)))
        val transientReply = turn.dropLast(1) + ChatMessage.AgentText("not persisted")
        assertEquals(LastTurnEditState(3, null, MessageEditMode.Rewind), computeLastTurnEdit(state(transientReply)))
    }
}
