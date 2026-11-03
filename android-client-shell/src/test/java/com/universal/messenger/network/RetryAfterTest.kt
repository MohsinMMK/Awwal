package com.universal.messenger.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** RFC 9110 §10.2.3 / §5.6.7 `Retry-After` parsing. */
class RetryAfterTest {
    // Sun, 06 Nov 1994 08:49:37 GMT
    private val rfcExampleMillis = 784_111_777_000L

    @Test
    fun delaySecondsAreParsed() {
        assertEquals(0L, RetryAfter.parseMillis("0", 0L))
        assertEquals(27_000L, RetryAfter.parseMillis("27", 0L))
    }

    @Test
    fun delaySecondsWithWhitespaceOrSignAreRejected() {
        assertNull(RetryAfter.parseMillis("   27", 0L))
        assertNull(RetryAfter.parseMillis("-1", 0L))
        assertNull(RetryAfter.parseMillis("2.5", 0L))
    }

    @Test
    fun hugeDelayIsClampedToOneHour() {
        assertEquals(RetryAfter.MAX_HONORED_MILLIS, RetryAfter.parseMillis("99999999", 0L))
        assertEquals(RetryAfter.MAX_HONORED_MILLIS, RetryAfter.parseMillis("999999999999999999999", 0L))
    }

    @Test
    fun imfFixdateInTheFutureAndPast() {
        val now = rfcExampleMillis - 30_000L
        assertEquals(30_000L, RetryAfter.parseMillis("Sun, 06 Nov 1994 08:49:37 GMT", now))
        assertEquals(0L, RetryAfter.parseMillis("Sun, 06 Nov 1994 08:49:37 GMT", rfcExampleMillis + 5_000L))
    }

    @Test
    fun rfc850TwoDigitYearResolvesToThePastCentury() {
        // From 2026 a literal 2094 would be more than 50 years ahead, so "94" means 1994.
        val now2026 = 1_793_000_000_000L
        assertEquals(rfcExampleMillis, RetryAfter.parseHttpDateMillis("Sunday, 06-Nov-94 08:49:37 GMT", now2026))
        assertEquals(10_000L, RetryAfter.parseMillis("Sunday, 06-Nov-94 08:49:37 GMT", rfcExampleMillis - 10_000L))
    }

    @Test
    fun asctimeDateIsAccepted() {
        assertEquals(rfcExampleMillis, RetryAfter.parseHttpDateMillis("Sun Nov  6 08:49:37 1994", 0L))
    }

    @Test
    fun numericOffsetAndGarbageAreRejected() {
        assertNull(RetryAfter.parseMillis("Sun, 06 Nov 1994 08:49:37 +0000", 0L))
        assertNull(RetryAfter.parseMillis("abc", 0L))
        assertNull(RetryAfter.parseMillis("", 0L))
        assertNull(RetryAfter.parseMillis(null, 0L))
    }
}
