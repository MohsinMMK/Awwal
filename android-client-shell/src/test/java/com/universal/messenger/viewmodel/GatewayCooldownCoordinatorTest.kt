package com.universal.messenger.viewmodel

import com.universal.messenger.model.SendCooldownUi
import com.universal.messenger.network.GatewayHttpFailure
import com.universal.messenger.network.RateLimitItem
import com.universal.messenger.prefs.GatewayCooldown
import com.universal.messenger.prefs.InMemoryGatewayCooldownSource
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GatewayCooldownCoordinatorTest {
    private fun TestScope.coordinator(published: MutableList<SendCooldownUi?>): GatewayCooldownCoordinator {
        val clock = { testScheduler.currentTime }
        return GatewayCooldownCoordinator(
            store = InMemoryGatewayCooldownSource(clock),
            scope = backgroundScope,
            nowMillis = clock
        ) { published += it }
    }

    @Test
    fun ticksOncePerSecondAndPublishesNullAtTheEnd() = runTest {
        val published = mutableListOf<SendCooldownUi?>()
        val coordinator = coordinator(published)
        coordinator.bind("gw")
        runCurrent()
        assertEquals(3_000L, coordinator.onChatFailure(GatewayHttpFailure.RateLimited(3_000, "chat-stream", null)))
        runCurrent()
        assertEquals(SendCooldownUi(GatewayCooldown.Reason.RATE_LIMITED, 3_000, 3_000), published.last())
        advanceTimeBy(1_001)
        assertEquals(2_000L, published.last()?.remainingMillis)
        advanceTimeBy(5_000)
        assertNull(published.last())
        val ticks = published.filterNotNull().map { it.remainingMillis }
        assertEquals(listOf(3_000L, 2_000L, 1_000L), ticks)
        assertEquals(0L, coordinator.remainingMillis())
        // Ticker stopped: no further publications while idle.
        val size = published.size
        advanceTimeBy(10_000)
        assertEquals(size, published.size)
    }

    @Test
    fun proactiveExhaustedQuotaStartsCooldown() = runTest {
        val published = mutableListOf<SendCooldownUi?>()
        val coordinator = coordinator(published)
        coordinator.bind("gw")
        runCurrent()
        assertNull(coordinator.onChatResponseHeaders(listOf(RateLimitItem("chat-stream", 3, 5)), null))
        assertEquals(5_000L, coordinator.onChatResponseHeaders(listOf(RateLimitItem("chat-stream", 0, 5)), null))
        runCurrent()
        assertEquals(GatewayCooldown.Reason.QUOTA_EXHAUSTED, published.last()?.reason)
        assertEquals(5_000L, published.last()?.totalMillis)
    }

    @Test
    fun failuresWithoutWaitOrOtherStatusesAreIgnored() = runTest {
        val published = mutableListOf<SendCooldownUi?>()
        val coordinator = coordinator(published)
        coordinator.bind("gw")
        runCurrent()
        assertNull(coordinator.onChatFailure(GatewayHttpFailure.RateLimited(null, null, null)))
        assertNull(coordinator.onChatFailure(GatewayHttpFailure.Unavailable(null, "X", null)))
        assertNull(coordinator.onChatFailure(GatewayHttpFailure.Other(422)))
        runCurrent()
        assertTrue(published.all { it == null })
    }

    @Test
    fun rebindingToAnotherGatewayCancelsTheTicker() = runTest {
        val published = mutableListOf<SendCooldownUi?>()
        val coordinator = coordinator(published)
        coordinator.bind("gw-a")
        runCurrent()
        coordinator.onChatFailure(GatewayHttpFailure.Unavailable(30_000, "HERMES_RPC_UNAVAILABLE", null))
        runCurrent()
        assertEquals(GatewayCooldown.Reason.UNAVAILABLE, published.last()?.reason)
        coordinator.bind("gw-b")
        runCurrent()
        assertNull(published.last())
        val size = published.size
        advanceTimeBy(5_000)
        assertEquals(size, published.size)
        assertEquals(0L, coordinator.remainingMillis())
    }
}
