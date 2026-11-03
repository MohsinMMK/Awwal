package com.universal.messenger.voice

import android.speech.SpeechRecognizer
import com.universal.messenger.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DictationErrorMappingTest {
    @Test
    fun everyRecognizerErrorMapsToSpecificCopy() {
        val expected = mapOf(
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT to DictationError.Network,
            SpeechRecognizer.ERROR_NETWORK to DictationError.Network,
            SpeechRecognizer.ERROR_AUDIO to DictationError.Stopped,
            SpeechRecognizer.ERROR_SERVER to DictationError.Network,
            SpeechRecognizer.ERROR_CLIENT to DictationError.Stopped,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT to DictationError.NoMatch,
            SpeechRecognizer.ERROR_NO_MATCH to DictationError.NoMatch,
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY to DictationError.Busy,
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS to DictationError.PermissionDenied,
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS to DictationError.Busy,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED to DictationError.Network,
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED to DictationError.LanguageUnavailable,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE to DictationError.LanguageUnavailable
        )
        assertEquals((1..13).toSet(), expected.keys)
        expected.forEach { (code, error) -> assertEquals("code $code", error, DictationError.from(code)) }
    }

    @Test
    fun messagesAndRetryability() {
        assertEquals(R.string.voice_error_no_match, DictationError.NoMatch.messageRes)
        assertEquals(R.string.voice_error_network, DictationError.Network.messageRes)
        assertEquals(R.string.voice_error_busy, DictationError.Busy.messageRes)
        assertEquals(R.string.voice_error_language, DictationError.LanguageUnavailable.messageRes)
        assertEquals(R.string.voice_permission_denied, DictationError.PermissionDenied.messageRes)
        assertEquals(R.string.voice_error_stopped, DictationError.Stopped.messageRes)
        assertTrue(DictationError.NoMatch.retryable)
        assertTrue(DictationError.Busy.retryable)
        assertFalse(DictationError.PermissionDenied.retryable)
        assertFalse(DictationError.LanguageUnavailable.retryable)
    }

    @Test
    fun unknownCodeIsGeneric() {
        assertEquals(DictationError.Unknown, DictationError.from(99))
        assertEquals(DictationError.Unknown, DictationError.from(-1))
        assertEquals(R.string.voice_error_stopped, DictationError.Unknown.messageRes)
    }
}
