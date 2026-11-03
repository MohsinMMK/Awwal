package com.universal.messenger.attachments

import android.content.Intent
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ShareIntentParserTest {
    @Test
    fun parseShareIntentReturnsNullWithoutAction() {
        assertEquals(null, parseShareIntent(null))
    }

    @Test
    fun directShareKeepsThePayloadWhenTheShortcutIdIsPresent() {
        // T4-F2: the Sharesheet adds EXTRA_SHORTCUT_ID; the payload parse is unchanged and the
        // target is resolved separately (ConversationLaunchIntents.parse).
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "  Shared note  ")
            .putExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID, "c_0123456789abcdef0123456789abcdef01234567")
        assertEquals(ParsedSharePayload(text = "Shared note", mimeType = "text/plain"), parseShareIntent(intent))
    }

    @Test
    fun emptySharesAreIgnored() {
        assertEquals(null, parseShareIntent(Intent(Intent.ACTION_SEND).setType("text/plain")))
        assertEquals(null, parseShareIntent(Intent(Intent.ACTION_VIEW)))
    }
}
