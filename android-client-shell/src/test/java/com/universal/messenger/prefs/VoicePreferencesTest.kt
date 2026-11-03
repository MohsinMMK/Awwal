package com.universal.messenger.prefs

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class VoicePreferencesTest {
    private val prefs = VoicePreferences(ApplicationProvider.getApplicationContext())

    @Test
    fun defaultsAreOffAndDependenciesAreEnforced() = runTest {
        prefs.update { VoiceSettings() }
        assertEquals(VoiceSettings(), prefs.settings.first())

        // Auto-send without voice mode is normalised away.
        prefs.update { it.copy(autoSendDictation = true, autoListenAfterReply = true) }
        assertEquals(VoiceSettings(), prefs.settings.first())

        prefs.update { it.copy(voiceModeEnabled = true, autoListenAfterReply = true, autoSendDictation = true) }
        assertEquals(VoiceSettings(true, true, true, false), prefs.settings.first())

        // Turning voice mode off clears auto-listen and auto-send.
        prefs.update { it.copy(voiceModeEnabled = false) }
        assertEquals(VoiceSettings(), prefs.settings.first())

        prefs.update { it.copy(preferOnDeviceRecognition = true) }
        assertEquals(VoiceSettings(preferOnDeviceRecognition = true), prefs.settings.first())
        prefs.update { VoiceSettings() }
    }

    @Test
    fun normalizedIsPure() {
        assertEquals(
            VoiceSettings(voiceModeEnabled = true, autoListenAfterReply = false, autoSendDictation = false),
            VoiceSettings(voiceModeEnabled = true, autoListenAfterReply = false, autoSendDictation = true).normalized()
        )
    }
}
