package com.universal.messenger.ui.voice

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.universal.messenger.R
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.isActive
import com.universal.messenger.prefs.VoiceSettings
import com.universal.messenger.voice.PlaybackState
import com.universal.messenger.voice.SpeechPlaybackController
import com.universal.messenger.voice.speakableText
import kotlinx.coroutines.delay

/**
 * Decides when a reply should be read automatically: only on an observed transition from an active
 * run (`Loading`/`Streaming`) to `Done` with non-blank text, in the same conversation where the run
 * was observed starting. Restored history (`Idle → Done`), stopped/errored runs and runs that
 * finish after the user switched conversation are never spoken.
 */
internal class AutoReadTracker {
    private var previous: StreamingState = StreamingState.Idle
    private var runSessionKey: String? = null

    fun onState(state: StreamingState, sessionKey: String): String? {
        val wasActive = previous.isActive()
        previous = state
        if (state.isActive()) {
            if (!wasActive) runSessionKey = sessionKey
            return null
        }
        val startedHere = runSessionKey == sessionKey
        runSessionKey = null
        return if (wasActive && startedHere && state is StreamingState.Done && state.text.isNotBlank()) {
            state.text
        } else {
            null
        }
    }
}

/** What the voice status bar shows. */
enum class VoiceBarStatus { Hidden, VoiceModeIdle, Speaking, ReadingReply, Listening, FocusDenied, MicUnavailable, DictationReady }

/** One-shot notices shown in the voice status bar for a short time. */
private enum class VoiceNotice { FocusDenied, MicUnavailable, DictationReady }

private const val AutoReadKeyPrefix = "auto:"
private const val NoticeMillis = 8_000L

@Stable
class VoiceModeHandle internal constructor() {
    var playbackState: PlaybackState by mutableStateOf(PlaybackState.Initializing)
        internal set

    /** Key of the message being spoken (a bubble id for Read aloud, `auto:…` for voice mode). */
    var speakingKey: String? by mutableStateOf(null)
        internal set

    /** Raw text of the reply being spoken, used to find its bubble for auto-read keys. */
    var speakingText: String? by mutableStateOf(null)
        internal set

    var status: VoiceBarStatus by mutableStateOf(VoiceBarStatus.Hidden)
        internal set

    /** Read aloud is offered only when the engine initialised with a usable language. */
    val canReadAloud: Boolean
        get() = when (playbackState) {
            PlaybackState.Ready, is PlaybackState.Speaking, PlaybackState.FocusDenied -> true
            else -> false
        }

    internal var readAloudAction: (String, String) -> Unit = { _, _ -> }
    internal var stopAction: () -> Unit = {}
    internal var turnOffAction: () -> Unit = {}
    internal var stopCycleAction: () -> Unit = {}

    fun readAloud(messageKey: String, markdown: String) = readAloudAction(messageKey, markdown)

    /** Ends the current speech/listen cycle (touch, typing, send, navigation, background). */
    fun stop() = stopAction()

    fun turnOff() = turnOffAction()

    /** Status bar Stop: ends speech and any voice-mode listening in progress. */
    fun stopCycle() = stopCycleAction()

    internal fun isAutoKey(key: String?) = key?.startsWith(AutoReadKeyPrefix) == true
}

/**
 * Owns the [SpeechPlaybackController] for the chat destination and implements voice mode:
 * auto-read of newly completed replies, optional auto-listen after speaking (only with an existing
 * `RECORD_AUDIO` grant), and optional auto-send of hands-free dictation when the composer could
 * submit (never `/commands`, never while streaming, cooling down or with attachments).
 */
@Composable
fun rememberVoiceMode(
    settings: VoiceSettings,
    onUpdateSettings: ((VoiceSettings) -> VoiceSettings) -> Unit,
    streamingState: StreamingState,
    sessionKey: String,
    latestAgentIndex: Int,
    dictation: ComposerDictationHandle,
    composerState: TextFieldState,
    canSubmit: () -> Boolean,
    onAutoSend: (String) -> Unit,
    playbackFactory: (android.content.Context) -> SpeechPlaybackController = { SpeechPlaybackController(it) }
): VoiceModeHandle {
    val appContext = LocalContext.current.applicationContext
    val playback = remember(appContext) { playbackFactory(appContext) }
    val handle = remember { VoiceModeHandle() }
    val tracker = remember { AutoReadTracker() }
    val codePlaceholder = stringResource(R.string.voice_code_block_omitted)
    val linkPlaceholder = stringResource(R.string.voice_link_placeholder)
    val currentSettings by rememberUpdatedState(settings)
    val currentCanSubmit by rememberUpdatedState(canSubmit)
    val currentOnAutoSend by rememberUpdatedState(onAutoSend)
    val currentComposer by rememberUpdatedState(composerState)
    val currentAgentIndex by rememberUpdatedState(latestAgentIndex)
    var notice by remember { mutableStateOf<VoiceNotice?>(null) }
    var micHintShown by remember { mutableStateOf(false) }

    val playbackState by playback.state.collectAsStateWithLifecycle()

    fun speak(key: String, markdown: String) {
        notice = null
        handle.speakingText = markdown
        val spoken = playback.speak(key, speakableText(markdown, codePlaceholder, linkPlaceholder))
        if (!spoken && playback.state.value == PlaybackState.FocusDenied) notice = VoiceNotice.FocusDenied
    }

    DisposableEffect(playback) {
        onDispose { playback.shutdown() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { playback.stop() }

    LaunchedEffect(streamingState, sessionKey) {
        val text = tracker.onState(streamingState, sessionKey) ?: return@LaunchedEffect
        if (currentSettings.voiceModeEnabled) {
            speak("$AutoReadKeyPrefix$sessionKey:$currentAgentIndex", text)
        }
    }
    LaunchedEffect(playback) {
        playback.completed.collect { key ->
            val prefs = currentSettings
            if (!handle.isAutoKey(key) || !prefs.voiceModeEnabled || !prefs.autoListenAfterReply) return@collect
            if (!dictation.startIfPermitted() && !micHintShown) {
                micHintShown = true
                notice = VoiceNotice.MicUnavailable
            }
        }
    }
    LaunchedEffect(dictation) {
        dictation.finalResults.collect { result ->
            val prefs = currentSettings
            if (!result.autoStarted || !prefs.voiceModeEnabled || !prefs.autoSendDictation) return@collect
            val composer = currentComposer
            val text = composer.text.toString().trim()
            val isCommand = text.startsWith("/") || result.text.trimStart().startsWith("/")
            if (text.isNotEmpty() && !isCommand && currentCanSubmit()) {
                currentOnAutoSend(text)
                composer.clearText()
            } else {
                // Never clear text the composer would not send (cooldown, streaming, commands).
                notice = VoiceNotice.DictationReady
            }
        }
    }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(NoticeMillis)
            notice = null
        }
    }

    handle.playbackState = playbackState
    val speaking = playbackState as? PlaybackState.Speaking
    handle.speakingKey = speaking?.messageKey
    if (speaking == null) handle.speakingText = null
    handle.status = when {
        speaking != null && settings.voiceModeEnabled -> VoiceBarStatus.Speaking
        speaking != null -> VoiceBarStatus.ReadingReply
        notice == VoiceNotice.FocusDenied -> VoiceBarStatus.FocusDenied
        notice == VoiceNotice.MicUnavailable -> VoiceBarStatus.MicUnavailable
        notice == VoiceNotice.DictationReady -> VoiceBarStatus.DictationReady
        settings.voiceModeEnabled && dictation.uiState.isActive -> VoiceBarStatus.Listening
        settings.voiceModeEnabled -> VoiceBarStatus.VoiceModeIdle
        else -> VoiceBarStatus.Hidden
    }
    handle.readAloudAction = { key, markdown -> speak(key, markdown) }
    handle.stopAction = {
        playback.stop()
        if (notice == VoiceNotice.FocusDenied) notice = null
    }
    handle.stopCycleAction = {
        playback.stop()
        if (dictation.uiState.isActive) dictation.cancel()
        notice = null
    }
    handle.turnOffAction = {
        playback.stop()
        dictation.cancel()
        notice = null
        onUpdateSettings { it.copy(voiceModeEnabled = false) }
    }
    return handle
}
