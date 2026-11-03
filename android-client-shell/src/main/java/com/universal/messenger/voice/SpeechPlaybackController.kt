package com.universal.messenger.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.annotation.MainThread
import java.util.Locale
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface PlaybackState {
    data object Initializing : PlaybackState
    data object Ready : PlaybackState
    data class Unavailable(val reason: Reason) : PlaybackState {
        enum class Reason { Engine, Language }
    }
    data class Speaking(val messageKey: String) : PlaybackState
    data object FocusDenied : PlaybackState
}

/**
 * Reads agent replies aloud with the platform [TextToSpeech] engine, following the TextToSpeech,
 * UtteranceProgressListener and audio-focus guides:
 *
 * - usable only after `OnInitListener` reports `SUCCESS`; [shutdown] releases the engine;
 * - audio attributes `USAGE_ASSISTANT` + `CONTENT_TYPE_SPEECH`;
 * - one [AudioFocusRequest] (`AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, `setWillPauseWhenDucked(true)`,
 *   no delayed gain) is requested right before speaking and abandoned with the same instance when
 *   playback ends or stops. If focus is not granted (call in progress, or not the top app on
 *   API 35+), nothing is spoken and the state becomes [PlaybackState.FocusDenied];
 * - any focus loss stops speech (spoken content pauses rather than ducks) with no auto-resume;
 * - long replies are chunked to `getMaxSpeechInputLength()` with `QUEUE_FLUSH` then `QUEUE_ADD`;
 * - utterance callbacks arrive on binder threads and are posted to [mainHandler].
 */
@MainThread
class SpeechPlaybackController(
    context: Context,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
    private val locale: () -> Locale = { Locale.getDefault() }
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)

    private val _state = MutableStateFlow<PlaybackState>(PlaybackState.Initializing)
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _completed = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Emits a message key when its last chunk finished normally (not on stop or error). */
    val completed: SharedFlow<String> = _completed.asSharedFlow()

    internal val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANT)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> stop()
        }
    }

    internal val focusRequest: AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(audioAttributes)
            .setWillPauseWhenDucked(true)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(focusChangeListener, mainHandler)
            .build()

    private var generation = 0
    private var currentKey: String? = null
    private var lastUtteranceId: String? = null
    private var holdsFocus = false
    private var shutDown = false

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            mainHandler.post { onUtteranceFinished(utteranceId, completedNormally = true) }
        }

        @Deprecated("Deprecated in API 21; onError(String, Int) is also overridden.")
        override fun onError(utteranceId: String?) {
            mainHandler.post { onUtteranceFinished(utteranceId, completedNormally = false) }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            mainHandler.post { onUtteranceFinished(utteranceId, completedNormally = false) }
        }

        override fun onStop(utteranceId: String?, interrupted: Boolean) {
            mainHandler.post { onUtteranceFinished(utteranceId, completedNormally = false) }
        }
    }

    private val initListener = TextToSpeech.OnInitListener { status ->
        // The engine may call back during construction; handle it once `tts` is assigned.
        if (ttsOrNull == null) mainHandler.post { onInit(status) } else onInit(status)
    }

    private var ttsOrNull: TextToSpeech? = null
    private val tts: TextToSpeech = TextToSpeech(appContext, initListener).also { ttsOrNull = it }

    private fun onInit(status: Int) {
        if (shutDown) return
        if (status != TextToSpeech.SUCCESS) {
            _state.value = PlaybackState.Unavailable(PlaybackState.Unavailable.Reason.Engine)
            return
        }
        tts.setAudioAttributes(audioAttributes)
        tts.setOnUtteranceProgressListener(progressListener)
        val language = tts.setLanguage(locale())
        _state.value = if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
            PlaybackState.Unavailable(PlaybackState.Unavailable.Reason.Language)
        } else {
            PlaybackState.Ready
        }
    }

    /** True once the engine initialised with a usable language. */
    val isAvailable: Boolean
        get() = when (_state.value) {
            PlaybackState.Ready, is PlaybackState.Speaking, PlaybackState.FocusDenied -> true
            else -> false
        }

    /**
     * Speaks [text] (already sanitised with [speakableText]) as [messageKey]; the latest call wins
     * (`QUEUE_FLUSH`). Returns false when nothing was spoken.
     */
    fun speak(messageKey: String, text: String): Boolean {
        if (!isAvailable) return false
        stop()
        val chunks = chunkForSpeech(text, TextToSpeech.getMaxSpeechInputLength())
        if (chunks.isEmpty()) return false
        if (audioManager?.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            _state.value = PlaybackState.FocusDenied
            return false
        }
        holdsFocus = true
        generation += 1
        val prefix = "$messageKey#$generation#"
        currentKey = messageKey
        lastUtteranceId = prefix + chunks.lastIndex
        _state.value = PlaybackState.Speaking(messageKey)
        chunks.forEachIndexed { index, chunk ->
            val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            if (tts.speak(chunk, mode, null, prefix + index) == TextToSpeech.ERROR) {
                // Earlier chunks are already queued: flush them so nothing plays without focus.
                tts.stop()
                finish(completedNormally = false)
                return false
            }
        }
        return true
    }

    /** Stops speech, discards the queue and abandons audio focus. */
    fun stop() {
        val wasSpeaking = currentKey != null
        if (wasSpeaking) tts.stop()
        finish(completedNormally = false)
        if (_state.value == PlaybackState.FocusDenied) _state.value = PlaybackState.Ready
    }

    fun shutdown() {
        stop()
        shutDown = true
        tts.shutdown()
        _state.value = PlaybackState.Unavailable(PlaybackState.Unavailable.Reason.Engine)
    }

    private fun onUtteranceFinished(utteranceId: String?, completedNormally: Boolean) {
        val key = currentKey ?: return
        val id = utteranceId ?: return
        if (!id.startsWith("$key#$generation#")) return
        if (completedNormally && id != lastUtteranceId) return
        // An error/stop on any chunk ends the session: flush the chunks still queued in the
        // engine before abandoning focus, so no audio keeps playing that Stop cannot reach.
        if (!completedNormally) tts.stop()
        finish(completedNormally)
    }

    private fun finish(completedNormally: Boolean) {
        val key = currentKey
        currentKey = null
        lastUtteranceId = null
        if (holdsFocus) {
            audioManager?.abandonAudioFocusRequest(focusRequest)
            holdsFocus = false
        }
        if (_state.value is PlaybackState.Speaking) _state.value = PlaybackState.Ready
        if (completedNormally && key != null) _completed.tryEmit(key)
    }
}
