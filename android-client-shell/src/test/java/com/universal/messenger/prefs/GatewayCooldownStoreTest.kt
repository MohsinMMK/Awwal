package com.universal.messenger.prefs

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class GatewayCooldownStoreTest {
    private var now = 1_000_000L
    private val store = GatewayCooldownStore(ApplicationProvider.getApplicationContext()) { now }

    private fun cooldown(until: Long, reason: GatewayCooldown.Reason = GatewayCooldown.Reason.RATE_LIMITED) =
        GatewayCooldown(untilEpochMillis = until, reason = reason, policy = "chat-stream", startedAtEpochMillis = now)

    @Test
    fun recordKeepsTheLaterDeadline() = runTest {
        store.clear("gw-a")
        store.record("gw-a", cooldown(now + 30_000))
        store.record("gw-a", cooldown(now + 5_000))
        assertEquals(now + 30_000, store.current("gw-a", now)?.untilEpochMillis)
        store.record("gw-a", cooldown(now + 60_000, GatewayCooldown.Reason.UNAVAILABLE))
        assertEquals(GatewayCooldown.Reason.UNAVAILABLE, store.current("gw-a", now)?.reason)
    }

    @Test
    fun currentAndObserveReturnNullAfterExpiry() = runTest {
        store.clear("gw-b")
        store.record("gw-b", cooldown(now + 1_000))
        assertNotNull(store.observe("gw-b").first())
        assertNull(store.current("gw-b", now + 1_000))
        now += 2_000
        assertNull(store.observe("gw-b").first())
    }

    @Test
    fun cooldownsAreIsolatedPerGateway() = runTest {
        store.clear("gw-c")
        store.clear("gw-d")
        store.record("gw-c", cooldown(now + 10_000))
        assertNotNull(store.current("gw-c", now))
        assertNull(store.current("gw-d", now))
    }

    @Test
    fun entriesOlderThanAnHourArePrunedOnWrite() = runTest {
        store.record("gw-old", cooldown(now + 1_000))
        now += GatewayCooldownStore.PRUNE_AFTER_MILLIS + 5_000
        store.record("gw-new", cooldown(now + 1_000))
        now -= GatewayCooldownStore.PRUNE_AFTER_MILLIS + 5_000
        // Even with the clock moved back the pruned entry is gone from storage.
        assertNull(store.current("gw-old", now))
    }
}
