package com.universal.messenger.viewmodel

import com.universal.messenger.model.LiveStreamConnectionUi
import com.universal.messenger.network.DropReason
import com.universal.messenger.network.GatewayStreamEvent
import com.universal.messenger.network.RateLimitItem
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamConnectionCoordinatorTest {
    @Test
    fun mapsEventsAndAutoClearsResumed() = runTest {
        var published: LiveStreamConnectionUi? = null
        val connected = mutableListOf<GatewayStreamEvent.Connected>()
        val coordinator = StreamConnectionCoordinator(backgroundScope, { published = it }, { connected += it })

        coordinator.onEvent(1, GatewayStreamEvent.Connected("str", resumed = false, rateLimit = listOf(RateLimitItem("chat-stream", 0, 5))))
        assertEquals(1, connected.size)
        assertNull(published)

        coordinator.onEvent(1, GatewayStreamEvent.WaitingForNetwork)
        assertEquals(LiveStreamConnectionUi.WaitingForNetwork, published)
        coordinator.onEvent(1, GatewayStreamEvent.Reconnecting(2, 6, 1_000, DropReason.CONNECTION_CLOSED))
        assertEquals(LiveStreamConnectionUi.Reconnecting(2, 6), published)

        coordinator.onFrame(1)
        assertEquals(LiveStreamConnectionUi.Resumed, published)
        advanceTimeBy(1_900)
        assertEquals(LiveStreamConnectionUi.Resumed, published)
        advanceTimeBy(200)
        runCurrent()
        assertNull(published)

        coordinator.onFrame(1)
        assertNull("frames without a drop do not show Resumed", published)
    }

    @Test
    fun staleRunTokensAreIgnored() = runTest {
        var published: LiveStreamConnectionUi? = null
        val coordinator = StreamConnectionCoordinator(backgroundScope, { published = it })
        coordinator.onEvent(5, GatewayStreamEvent.WaitingForNetwork)
        coordinator.onEvent(4, GatewayStreamEvent.Reconnecting(1, 6, 0, DropReason.NETWORK_CHANGED))
        assertEquals(LiveStreamConnectionUi.WaitingForNetwork, published)
        coordinator.clear(4)
        assertEquals(LiveStreamConnectionUi.WaitingForNetwork, published)
        coordinator.clear(5)
        assertNull(published)
    }
}
