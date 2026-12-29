package com.universal.messenger.voice

import android.annotation.SuppressLint
import android.speech.SpeechRecognizer
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.universal.messenger.R

/** How voice typing can run on this device. */
enum class DictationAvailability {
    /** An in-app `SpeechRecognizer` service is installed (streams partial results). */
    InApp,

    /** No recognizer service, but an `ACTION_RECOGNIZE_SPEECH` activity resolves. */
    SystemActivityOnly,

    /** Neither exists: the mic button is hidden. */
    Unavailable
}

enum class DictationPhase { Idle, Starting, Listening, Processing }

/** Controller-level recognition state, driven by `RecognitionListener` callbacks. */
sealed interface DictationState {
    data object Idle : DictationState
    data object Starting : DictationState
    data class Listening(val partial: String, val level: Float) : DictationState
    data class Processing(val partial: String) : DictationState
    data class Final(val text: String) : DictationState
    /** [partial] repeats the last partial text: a collector may never see the state before this one. */
    data class Error(
        val error: DictationError,
        val micMayBeOff: Boolean = false,
        val partial: String = ""
    ) : DictationState
}

/**
 * User-facing mapping of `SpeechRecognizer.ERROR_*` codes
 * (https://developer.android.com/reference/android/speech/SpeechRecognizer).
 */
enum class DictationError(@param:StringRes val messageRes: Int, val retryable: Boolean) {
    NoMatch(R.string.voice_error_no_match, retryable = true),
    Network(R.string.voice_error_network, retryable = true),
    Busy(R.string.voice_error_busy, retryable = true),
    LanguageUnavailable(R.string.voice_error_language, retryable = false),
    PermissionDenied(R.string.voice_permission_denied, retryable = false),
    Stopped(R.string.voice_error_stopped, retryable = true),
    Unknown(R.string.voice_error_stopped, retryable = true);

    companion object {
        // The API 31 codes (TOO_MANY_REQUESTS, SERVER_DISCONNECTED, LANGUAGE_*) are compile-time
        // `static final int` constants, so comparing against them is safe on API 26+.
        @SuppressLint("InlinedApi")
        fun from(code: Int): DictationError = when (code) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> NoMatch
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> Network
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> Busy
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> LanguageUnavailable
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> PermissionDenied
            SpeechRecognizer.ERROR_AUDIO,
            SpeechRecognizer.ERROR_CLIENT -> Stopped
            else -> Unknown
        }
    }
}

/** Step of the official runtime-permission decision tree for `RECORD_AUDIO`. */
enum class MicPermissionStep { Granted, ShowRationale, Request }

/**
 * https://developer.android.com/training/permissions/requesting: use the feature when granted,
 * show educational UI when `shouldShowRequestPermissionRationale` is true, otherwise request.
 */
fun micPermissionStep(granted: Boolean, shouldShowRationale: Boolean): MicPermissionStep = when {
    granted -> MicPermissionStep.Granted
    shouldShowRationale -> MicPermissionStep.ShowRationale
    else -> MicPermissionStep.Request
}

/** Composer-facing voice input state (see T2 spec "Data / API contract"). */
@Immutable
data class VoiceInputUiState(
    val availability: DictationAvailability = DictationAvailability.Unavailable,
    val phase: DictationPhase = DictationPhase.Idle,
    val level: Float = 0f,
    val permissionDenied: Boolean = false,
    val statusMessage: String? = null
) {
    val isListening: Boolean get() = phase == DictationPhase.Listening
    val isActive: Boolean get() = phase != DictationPhase.Idle
    val visible: Boolean get() = availability != DictationAvailability.Unavailable
}
