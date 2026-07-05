package com.universal.messenger.attachments

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareIntentParserTest {
    @Test
    fun parseShareIntentReturnsNullWithoutAction() {
        assertEquals(null, parseShareIntent(null))
    }

    @Test
    fun firstShareStreamForActionReadsSingleStream() {
        val uri = Uri.parse("content://awwal.test/image/1")

        val stream = firstShareStreamForAction(
            action = android.content.Intent.ACTION_SEND,
            single = uri,
            multiple = null
        )

        assertEquals(uri, stream)
    }

    @Test
    fun firstShareStreamForActionReadsFirstStreamFromMultiShare() {
        val first = Uri.parse("content://awwal.test/file/1")
        val second = Uri.parse("content://awwal.test/file/2")

        val stream = firstShareStreamForAction(
            action = android.content.Intent.ACTION_SEND_MULTIPLE,
            single = null,
            multiple = listOf(first, second)
        )

        assertEquals(first, stream)
    }
}
