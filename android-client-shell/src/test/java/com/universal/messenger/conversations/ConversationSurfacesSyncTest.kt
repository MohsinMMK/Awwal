package com.universal.messenger.conversations

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** T4-F3: widget refresh policy on virtual time (debounce 1 s, skip duplicates, no widget → no work). */
class ConversationSurfacesSyncTest {
    private class FakeUpdater(var widgets: Boolean) : WidgetUpdater {
        var updates = 0
        var checks = 0
        override suspend fun hasWidgets(): Boolean { checks++; return widgets }
        override suspend fun updateAll() { updates++ }
    }

    private fun content(n: Int) = WidgetState.Content(emptyList<WidgetRow>().plus(List(n) { row(it) }), true)

    private fun row(i: Int) = WidgetRow(
        ConversationKey("a".repeat(64), "hermes", "s$i"), "T$i", "Hermes", "", i.toLong(), 0, false
    )

    @Test
    fun burstsCollapseIntoOneUpdate() = runTest {
        val states = MutableSharedFlow<WidgetState>()
        val updater = FakeUpdater(widgets = true)
        val job = launch { widgetSyncFlow(states, updater).collect {} }
        runCurrent()
        repeat(5) { i ->
            states.emit(content(i + 1))
            advanceTimeBy(200)
        }
        assertEquals(0, updater.updates)
        advanceTimeBy(1_001)
        assertEquals(1, updater.updates)

        // The same state again is skipped; a change after the quiet period updates once more.
        states.emit(content(5))
        advanceTimeBy(1_500)
        assertEquals(1, updater.updates)
        states.emit(WidgetState.Empty)
        advanceTimeBy(1_500)
        assertEquals(2, updater.updates)
        job.cancel()
    }

    @Test
    fun noPlacedWidgetMeansNoUpdate() = runTest {
        val states = MutableSharedFlow<WidgetState>()
        val updater = FakeUpdater(widgets = false)
        val job = launch { widgetSyncFlow(states, updater).collect {} }
        runCurrent()
        states.emit(content(1))
        advanceTimeBy(2_000)
        assertEquals(1, updater.checks)
        assertEquals(0, updater.updates)
        job.cancel()
    }
}
