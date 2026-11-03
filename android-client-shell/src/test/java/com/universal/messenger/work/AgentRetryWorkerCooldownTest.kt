package com.universal.messenger.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.universal.messenger.prefs.GatewayCooldown
import com.universal.messenger.prefs.InMemoryGatewayCooldownSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Gate test for `AgentRetryWorker`. A full `TestListenableWorkerBuilder` run is descoped:
 * `GatewayPreferences` builds `KeystoreSecretStore`, and Robolectric has no `AndroidKeyStore`
 * provider, so the spec's fallback (test the extracted [cooldownGate]) is used, plus a check
 * that the official worker builder constructs the worker with the expected input contract.
 * https://developer.android.com/develop/background-work/background-tasks/testing/persistent/worker-impl
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AgentRetryWorkerCooldownTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun workerBuildsThroughTheOfficialTestBuilder() {
        val worker = TestListenableWorkerBuilder<AgentRetryWorker>(context)
            .setInputData(workDataOf("message_id" to 1))
            .setRunAttemptCount(3)
            .build()
        assertTrue(worker is AgentRetryWorker)
        assertEquals(3, worker.runAttemptCount)
    }

    @Test
    fun gateProceedsWithoutCooldownWaitsShortAndRetriesLong() = runTest {
        val store = InMemoryGatewayCooldownSource { 0L }
        val sleeps = mutableListOf<Long>()
        val sleep: suspend (Long) -> Unit = { sleeps += it }

        assertEquals(CooldownGateDecision.Proceed, cooldownGate(store, "gw", 0L, sleep, jitterMillis = 0))
        assertTrue(sleeps.isEmpty())

        store.record("gw", GatewayCooldown(45_000, GatewayCooldown.Reason.RATE_LIMITED))
        assertEquals(CooldownGateDecision.Proceed, cooldownGate(store, "gw", 0L, sleep, jitterMillis = 7))
        assertEquals(listOf(45_007L), sleeps)

        store.record("gw", GatewayCooldown(120_000, GatewayCooldown.Reason.UNAVAILABLE))
        assertEquals(CooldownGateDecision.Retry, cooldownGate(store, "gw", 0L, sleep, jitterMillis = 0))
        assertEquals(1, sleeps.size)
    }
}
