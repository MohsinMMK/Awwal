package com.universal.messenger.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** IETF draft-ietf-httpapi-ratelimit-headers-11 `RateLimit` (RFC 9651 List) parsing. */
class RateLimitHeaderTest {
    @Test
    fun parsesVerbatimExpressRateLimitDraft8OutputOnOneLine() {
        val items = RateLimitHeader.parse(listOf("\"api\"; r=88; t=640, \"chat-stream\"; r=0; t=27"))
        assertEquals(
            listOf(RateLimitItem("api", 88, 640), RateLimitItem("chat-stream", 0, 27)),
            items
        )
    }

    @Test
    fun combinesSeparateFieldLines() {
        val items = RateLimitHeader.parse(listOf("\"api\"; r=88; t=640", "\"chat-stream\"; r=0; t=27"))
        assertEquals(2, items.size)
        assertEquals("chat-stream", items[1].policy)
    }

    @Test
    fun exhaustedItemGivesCooldownOfItsWindow() {
        val items = RateLimitHeader.parse(listOf("\"api\"; r=88; t=640", "\"chat-stream\"; r=0; t=27"))
        assertEquals(27_000L, RateLimitHeader.cooldownMillis(null, items))
    }

    @Test
    fun retryAfterTakesPrecedenceOverWindow() {
        val items = RateLimitHeader.parse(listOf("\"chat-stream\"; r=0; t=27"))
        assertEquals(5_000L, RateLimitHeader.cooldownMillis(5_000L, items))
    }

    @Test
    fun positiveQuotaGivesNoCooldown() {
        assertNull(RateLimitHeader.cooldownMillis(null, RateLimitHeader.parse(listOf("\"api\"; r=3; t=60"))))
    }

    @Test
    fun malformedFieldsAreIgnoredEntirely() {
        assertTrue(RateLimitHeader.parse(listOf("\"api; r=1; t=2")).isEmpty())
        assertTrue(RateLimitHeader.parse(listOf("\"api\";; r=1; t=2")).isEmpty())
        assertTrue(RateLimitHeader.parse(listOf("\"api\"; r=abc; t=2")).isEmpty())
        assertTrue(RateLimitHeader.parse(listOf("\"api\"; r=1, \"chat\"; r=x")).isEmpty())
        assertTrue(RateLimitHeader.parse(listOf("\"api\"; r=1,")).isEmpty())
    }

    @Test
    fun itemWithoutRemainingIsDropped() {
        assertEquals(
            listOf(RateLimitItem("chat", 0, 9)),
            RateLimitHeader.parse(listOf("\"api\"; t=60, \"chat\"; r=0; t=9"))
        )
    }

    @Test
    fun tokenAndStringNamesAreBothAccepted() {
        assertEquals(
            listOf(RateLimitItem("default", 4, null), RateLimitItem("burst", 0, 1)),
            RateLimitHeader.parse(listOf("default;r=4, \"burst\";r=0;t=1;pk=:AbC=:"))
        )
    }
}
