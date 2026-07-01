package com.universal.messenger.attachments

import org.junit.Assert.assertEquals
import org.junit.Test

class ShareIntentParserTest {
    @Test
    fun parseShareIntentReturnsNullWithoutAction() {
        assertEquals(null, parseShareIntent(null))
    }
}