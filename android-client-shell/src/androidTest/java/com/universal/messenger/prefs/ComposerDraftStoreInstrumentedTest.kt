package com.universal.messenger.prefs

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposerDraftStoreInstrumentedTest {
    @Test
    fun draftsSurviveStoreRecreation() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val key = "hermes:${UUID.randomUUID()}"
        val original = ComposerDraftStore(context)
        original.save(mapOf(key to "preserve this draft during an update"))

        val restored = ComposerDraftStore(context).drafts.first()

        assertEquals("preserve this draft during an update", restored[key])
        original.save(restored - key)
    }
}
