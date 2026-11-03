package com.universal.messenger.conversations

import org.junit.Assert.assertEquals
import org.junit.Test

/** T4 0.1: the visible conversation is reported only while RESUMED, and cleared on pause without a frame. */
class ConversationVisibilityReporterTest {
    private val reported = mutableListOf<Pair<String, String>?>()
    private val reporter = ConversationVisibilityReporter { reported += it }

    @Test
    fun navigationBeforeResumeIsReportedOnResumeOnly() {
        reporter.onNavigation("hermes", "s1")
        assertEquals(listOf<Pair<String, String>?>(null), reported)
        reporter.onResume()
        assertEquals(listOf(null, "hermes" to "s1"), reported)
    }

    @Test
    fun pauseClearsSynchronouslyAndResumeReappliesTheLastNavigationPair() {
        reporter.onResume()
        reporter.onNavigation("hermes", "s1")
        reported.clear()

        // ON_PAUSE then ON_STOP back to back (screen off): no composition or frame is involved.
        reporter.onPause()
        assertEquals(listOf<Pair<String, String>?>(null), reported)

        reporter.onResume()
        assertEquals(listOf(null, "hermes" to "s1"), reported)
    }

    @Test
    fun navigationChangesWhileResumedAreReportedOnceEach() {
        reporter.onResume()
        reporter.onNavigation("hermes", "s1")
        reporter.onNavigation("hermes", "s1")
        reporter.onNavigation("hermes", "s2")
        reporter.onNavigation(null, null)
        reporter.onNavigation("hermes", "")
        assertEquals(listOf(null, "hermes" to "s1", "hermes" to "s2", null), reported)
    }

    @Test
    fun navigationWhilePausedIsHeldUntilResume() {
        reporter.onResume()
        reporter.onPause()
        reporter.onNavigation("hermes", "s3")
        assertEquals(listOf<Pair<String, String>?>(null), reported)
        reporter.onResume()
        assertEquals(listOf(null, "hermes" to "s3"), reported)
    }
}
