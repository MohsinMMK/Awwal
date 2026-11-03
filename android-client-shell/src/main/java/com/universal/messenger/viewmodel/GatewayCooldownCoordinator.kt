package com.universal.messenger.viewmodel

import com.universal.messenger.model.SendCooldownUi
import com.universal.messenger.network.GatewayHttpFailure
import com.universal.messenger.network.RateLimitHeader
import com.universal.messenger.network.RateLimitItem
import com.universal.messenger.prefs.GatewayCooldown
import com.universal.messenger.prefs.GatewayCooldownSource
import com.universal.messenger.prefs.InMemoryGatewayCooldownSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Owns the composer send cooldown for the installed gateway. The quota belongs to the device
 * credential at a gateway (not to one message), so state is keyed per gateway config id and
 * shared with `AgentRetryWorker` through [GatewayCooldownSource].
 *
 * A once-per-second ticker runs only while a cooldown is active and ends at expiry.
 */
internal class GatewayCooldownCoordinator(
    store: GatewayCooldownSource?,
    private val scope: CoroutineScope,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val publish: (SendCooldownUi?) -> Unit
) {
    private val source: GatewayCooldownSource = store ?: InMemoryGatewayCooldownSource(nowMillis)
    private var gatewayConfigId: String? = null
    private var observeJob: Job? = null

    @Volatile
    private var latest: GatewayCooldown? = null

    fun bind(gatewayConfigId: String) {
        if (this.gatewayConfigId == gatewayConfigId && observeJob?.isActive == true) return
        this.gatewayConfigId = gatewayConfigId
        observeJob?.cancel()
        latest = null
        publish(null)
        observeJob = scope.launch {
            source.observe(gatewayConfigId).collectLatest { cooldown ->
                latest = cooldown
                if (cooldown == null) {
                    publish(null)
                } else {
                    tick(cooldown)
                }
            }
        }
    }

    /** Records a 429/503 cooldown; returns the wait in milliseconds, or null when none applies. */
    fun onChatFailure(failure: GatewayHttpFailure): Long? {
        val (wait, reason, policy) = when (failure) {
            is GatewayHttpFailure.RateLimited ->
                Triple(failure.retryAfterMillis, GatewayCooldown.Reason.RATE_LIMITED, failure.policy)
            is GatewayHttpFailure.Unavailable ->
                Triple(failure.retryAfterMillis, GatewayCooldown.Reason.UNAVAILABLE, null)
            is GatewayHttpFailure.Other -> return null
        }
        return record(wait, reason, policy)
    }

    /**
     * Proactive pacing on a successful response: "A client SHOULD NOT exceed the available quota
     * within the time expressed in the effective window parameter" (RateLimit draft-11).
     */
    fun onChatResponseHeaders(rateLimit: List<RateLimitItem>, retryAfterMillis: Long?): Long? {
        val exhausted = rateLimit.firstOrNull { it.remaining == 0L } ?: return null
        val wait = RateLimitHeader.cooldownMillis(retryAfterMillis, rateLimit)
        return record(wait, GatewayCooldown.Reason.QUOTA_EXHAUSTED, exhausted.policy)
    }

    /** Remaining wait known to this process (also covers the gap before the store emits). */
    fun remainingMillis(): Long = latest?.remainingMillis(nowMillis()) ?: 0L

    private fun record(wait: Long?, reason: GatewayCooldown.Reason, policy: String?): Long? {
        val configId = gatewayConfigId ?: return null
        if (wait == null || wait <= 0L) return null
        val now = nowMillis()
        val cooldown = GatewayCooldown(
            untilEpochMillis = now + wait,
            reason = reason,
            policy = policy,
            startedAtEpochMillis = now
        )
        if ((latest?.untilEpochMillis ?: 0L) < cooldown.untilEpochMillis) latest = cooldown
        scope.launch { source.record(configId, cooldown) }
        return wait
    }

    private suspend fun tick(cooldown: GatewayCooldown) {
        val startRemaining = cooldown.remainingMillis(nowMillis())
        val total = (cooldown.untilEpochMillis - cooldown.startedAtEpochMillis)
            .takeIf { cooldown.startedAtEpochMillis > 0L && it >= startRemaining }
            ?: startRemaining
        var elapsedTicks = 0L
        while (true) {
            // Wall clock bounds the countdown; the tick counter keeps it finite when the clock
            // does not advance (virtual time in tests) or jumps backwards.
            val remaining = minOf(
                cooldown.remainingMillis(nowMillis()),
                startRemaining - elapsedTicks * TICK_MILLIS
            )
            if (remaining <= 0L) break
            publish(SendCooldownUi(cooldown.reason, total, remaining))
            delay(minOf(TICK_MILLIS, remaining))
            elapsedTicks++
        }
        if (latest == cooldown) latest = null
        publish(null)
    }

    private companion object {
        const val TICK_MILLIS = 1_000L
    }
}
