package com.universal.messenger.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T3-F2: the strings.xml copy and the JVM English mirror used by ViewModel tests stay identical. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class EditMessagesTest {
    private val app: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun androidResourcesMatchTheEnglishMirror() {
        val android = AndroidEditMessages(app)
        val english = EditMessages.English
        val pairs: List<Pair<String, (EditMessages) -> String>> = listOf(
            "onlyLastMessageEditable" to EditMessages::onlyLastMessageEditable,
            "undeliveredMessageChanged" to EditMessages::undeliveredMessageChanged,
            "onlyLatestReplyRegenerable" to EditMessages::onlyLatestReplyRegenerable,
            "regenerateTurnChanged" to EditMessages::regenerateTurnChanged,
            "finishRunBeforeEditing" to EditMessages::finishRunBeforeEditing,
            "rewindUnsupported" to EditMessages::rewindUnsupported,
            "messageNoLongerEditable" to EditMessages::messageNoLongerEditable,
            "messageStillSyncing" to EditMessages::messageStillSyncing,
            "hermesBusy" to EditMessages::hermesBusy,
            "conversationChangedElsewhere" to EditMessages::conversationChangedElsewhere,
            "hermesUnreachable" to EditMessages::hermesUnreachable,
            "rewoundButNotSent" to EditMessages::rewoundButNotSent,
            "undoPrefillFallback" to EditMessages::undoPrefillFallback
        )
        pairs.forEach { (name, message) -> assertEquals(name, message(english), message(android)) }
    }
}
