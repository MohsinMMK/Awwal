package com.universal.messenger.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.MainThread
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Wraps the platform [SpeechRecognizer] for composer dictation, following its reference
 * (https://developer.android.com/reference/android/speech/SpeechRecognizer):
 *
 * - every call happens on the main thread (callbacks also arrive there);
 * - the listener is set before `startListening`;
 * - the recogniser is not used for continuous recognition: one utterance per tap;
 * - after `stopListening()` the next start waits for `onResults`/`onError` (taps are ignored
 *   while [DictationState.Starting]/[DictationState.Processing], avoiding `ERROR_RECOGNIZER_BUSY`);
 * - [release] calls `destroy()`, which the reference makes mandatory.
 *
 * Audio never leaves the device through Awwal; the system speech service may process it online,
 * unless the on-device recogniser (API 31+) is preferred and available.
 */
@MainThread
class SpeechDictationController(
    private val context: Context,
    private val preferOnDevice: () -> Boolean
) {
    private val _state = MutableStateFlow<DictationState>(DictationState.Idle)
    val state: StateFlow<DictationState> = _state.asStateFlow()

    private var recognizer: SpeechRecognizer? = null
    private var recognizerIsOnDevice = false
    private var level = 0f
    private var firstLevel: Float? = null
    private var sawLevelChange = false
    private var silentNoMatchCount = 0

    /** True when the current recogniser came from `createOnDeviceSpeechRecognizer`. */
    internal val isUsingOnDeviceRecognizer: Boolean get() = recognizer != null && recognizerIsOnDevice

    fun availability(): DictationAvailability = when {
        SpeechRecognizer.isRecognitionAvailable(context) -> DictationAvailability.InApp
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(context.packageManager) != null ->
            DictationAvailability.SystemActivityOnly
        else -> DictationAvailability.Unavailable
    }

    /** True when an on-device recogniser exists (API 31+), for showing the privacy setting. */
    fun isOnDeviceRecognitionAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    fun start(locale: Locale = Locale.getDefault()) {
        when (_state.value) {
            DictationState.Starting, is DictationState.Listening, is DictationState.Processing -> return
            else -> Unit
        }
        val active = ensureRecognizer() ?: run {
            _state.value = DictationState.Error(DictationError.Stopped)
            return
        }
        level = 0f
        firstLevel = null
        sawLevelChange = false
        _state.value = DictationState.Starting
        active.setRecognitionListener(listener)
        active.startListening(buildRecognizerIntent(locale))
    }

    /** Ends capture early; the final result still arrives through `onResults`. */
    fun stop() {
        if (_state.value is DictationState.Listening || _state.value == DictationState.Starting) {
            recognizer?.stopListening()
        }
    }

    /** Cancels recognition and discards any pending result. */
    fun cancel() {
        recognizer?.cancel()
        _state.value = DictationState.Idle
    }

    /** Acknowledges a terminal [DictationState.Final]/[DictationState.Error] state. */
    fun acknowledge() {
        val current = _state.value
        if (current is DictationState.Final || current is DictationState.Error) _state.value = DictationState.Idle
    }

    fun release() {
        recognizer?.let {
            it.cancel()
            it.destroy()
        }
        recognizer = null
        _state.value = DictationState.Idle
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        val wantOnDevice = preferOnDevice() && isOnDeviceRecognitionAvailable()
        recognizer?.let { existing ->
            if (recognizerIsOnDevice == wantOnDevice) return existing
            existing.destroy()
            recognizer = null
        }
        return try {
            val created = if (wantOnDevice) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
            recognizerIsOnDevice = wantOnDevice
            recognizer = created
            created
        } catch (_: UnsupportedOperationException) {
            null
        }
    }

    private fun updateLevel(rmsdB: Float) {
        val next = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        val first = firstLevel ?: next.also { firstLevel = it }
        if (abs(next - first) >= LEVEL_STEP) sawLevelChange = true
        val current = _state.value
        if (current is DictationState.Listening && abs(next - level) >= LEVEL_STEP) {
            level = next
            _state.value = current.copy(level = next)
        }
    }

    private fun partialFrom(bundle: Bundle?): String? =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    private fun currentPartial(): String = when (val current = _state.value) {
        is DictationState.Listening -> current.partial
        is DictationState.Processing -> current.partial
        else -> ""
    }

    private fun fail(error: DictationError) {
        val silent = error == DictationError.NoMatch && !sawLevelChange
        silentNoMatchCount = if (silent) silentNoMatchCount + 1 else 0
        _state.value = DictationState.Error(error, silentNoMatchCount >= 2, partial = currentPartial())
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.value = DictationState.Listening(currentPartial(), level)
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) = updateLevel(rmsdB)

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _state.value = DictationState.Processing(currentPartial())
        }

        override fun onError(error: Int) = fail(DictationError.from(error))

        override fun onResults(results: Bundle?) {
            val text = partialFrom(results)?.trim().orEmpty()
            if (text.isEmpty()) {
                fail(DictationError.NoMatch)
            } else {
                silentNoMatchCount = 0
                _state.value = DictationState.Final(text)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialFrom(partialResults) ?: return
            _state.value = when (val current = _state.value) {
                is DictationState.Processing -> DictationState.Processing(partial)
                else -> DictationState.Listening(partial, level)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    companion object {
        private const val LEVEL_STEP = 0.05f

        /**
         * `ACTION_RECOGNIZE_SPEECH` extras per the RecognizerIntent reference: free-form model,
         * partial results, one hypothesis, BCP-47 language, and formatted output on API 33+
         * (index 0 is then the formatted hypothesis). `EXTRA_CALLING_PACKAGE` is never set.
         */
        // EXTRA_ENABLE_FORMATTING / FORMATTING_OPTIMIZE_QUALITY are inlined String constants and
        // are only added when the sdkInt parameter (Build.VERSION.SDK_INT in production) is 33+.
        @SuppressLint("InlinedApi")
        internal fun buildRecognizerIntent(locale: Locale, sdkInt: Int = Build.VERSION.SDK_INT): Intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
                if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                    putExtra(
                        RecognizerIntent.EXTRA_ENABLE_FORMATTING,
                        RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY
                    )
                }
            }
    }
}
