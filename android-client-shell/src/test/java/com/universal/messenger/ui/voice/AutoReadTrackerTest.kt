package com.universal.messenger.ui.voice

import com.universal.messenger.model.StreamingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoReadTrackerTest {
    @Test
    fun speaksOnlyActiveToDoneInSameSession() {
        val tracker = AutoReadTracker()
        assertNull(tracker.onState(StreamingState.Loading, "a"))
        assertNull(tracker.onState(StreamingState.Streaming("H"), "a"))
        assertEquals("Hi", tracker.onState(StreamingState.Done("Hi"), "a"))
        // Re-delivery of the same Done does not speak twice.
        assertNull(tracker.onState(StreamingState.Done("Hi"), "a"))
    }

    @Test
    fun ignoresRestoredStoppedErroredAndBlankRuns() {
        val tracker = AutoReadTracker()
        assertNull(tracker.onState(StreamingState.Done("restored"), "a"))
        tracker.onState(StreamingState.Streaming("x"), "a")
        assertNull(tracker.onState(StreamingState.Stopped("x", upstreamStopConfirmed = true), "a"))
        tracker.onState(StreamingState.Streaming("x"), "a")
        assertNull(tracker.onState(StreamingState.Error("boom", "x"), "a"))
        tracker.onState(StreamingState.Streaming(""), "a")
        assertNull(tracker.onState(StreamingState.Done("  "), "a"))
    }

    @Test
    fun ignoresRunsThatFinishAfterSessionSwitch() {
        val tracker = AutoReadTracker()
        tracker.onState(StreamingState.Streaming("x"), "a")
        assertNull(tracker.onState(StreamingState.Done("x"), "b"))
    }
}
