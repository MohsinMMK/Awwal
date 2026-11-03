package com.universal.messenger.viewmodel

import com.universal.messenger.model.LiveStreamConnectionUi
import com.universal.messenger.network.GatewayStreamEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Maps resumable-stream lifecycle events to [LiveStreamConnectionUi] for the run activity row.
 * Updates for a run other than the current [runToken] (the ViewModel's `streamingRunId`) are
 * ignored, like the existing `streamingRunId == runId` guards.
 */
internal class StreamConnectionCoordinator(
    private val scope: CoroutineScope,
    private val publish: (LiveStreamConnectionUi?) -> Unit,
    private val onConnected: (GatewayStreamEvent.Connected) -> Unit = {}
) {
    private var activeRun: Long? = null
    private var current: LiveStreamConnectionUi? = null
    private var clearJob: Job? = null

    /** Non-frame events only. */
    fun onEvent(runToken: Long, event: GatewayStreamEvent) {
        activeRun?.let { if (runToken < it) return }
        activeRun = runToken
        when (event) {
            is GatewayStreamEvent.Connected -> onConnected(event)
            is GatewayStreamEvent.Reconnecting -> set(LiveStreamConnectionUi.Reconnecting(event.attempt, event.maxAttempts))
            GatewayStreamEvent.WaitingForNetwork -> set(LiveStreamConnectionUi.WaitingForNetwork)
            is GatewayStreamEvent.Frame -> onFrame(runToken)
        }
    }

    /** The first frame after a drop flips to Resumed, which auto-clears after 2 s. */
    fun onFrame(runToken: Long) {
        if (activeRun != runToken) return
        val state = current ?: return
        if (state !is LiveStreamConnectionUi.Reconnecting && state != LiveStreamConnectionUi.WaitingForNetwork) return
        set(LiveStreamConnectionUi.Resumed)
        clearJob = scope.launch {
            delay(RESUMED_VISIBLE_MILLIS)
            if (activeRun == runToken && current == LiveStreamConnectionUi.Resumed) set(null)
        }
    }

    /** Run ended, cancelled, or the conversation switched. */
    fun clear(runToken: Long) {
        if (activeRun != null && activeRun != runToken) return
        activeRun = null
        if (current != null) set(null)
    }

    /** Stop/cancel path: clears regardless of the run token. */
    fun reset() {
        activeRun = null
        if (current != null) set(null)
    }

    private fun set(next: LiveStreamConnectionUi?) {
        clearJob?.cancel()
        clearJob = null
        current = next
        publish(next)
    }

    companion object {
        const val RESUMED_VISIBLE_MILLIS = 2_000L
    }
}
