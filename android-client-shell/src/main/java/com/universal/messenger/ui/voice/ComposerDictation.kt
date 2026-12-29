package com.universal.messenger.ui.voice

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.universal.messenger.R
import com.universal.messenger.voice.DictationAvailability
import com.universal.messenger.voice.DictationError
import com.universal.messenger.voice.DictationInsertion
import com.universal.messenger.voice.DictationPhase
import com.universal.messenger.voice.DictationState
import com.universal.messenger.voice.MicPermissionStep
import com.universal.messenger.voice.SpeechDictationController
import com.universal.messenger.voice.VoiceInputUiState
import com.universal.messenger.voice.applyDictation
import com.universal.messenger.voice.micPermissionStep
import java.util.Locale
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * State and actions for composer voice typing. Created by [rememberComposerDictation]; the chat
 * route passes [uiState] and [onMicClick] to the composer and uses [startIfPermitted] / [cancel]
 * for voice mode (T2-F2) and lifecycle events.
 */
/** A committed dictation result. */
data class DictationResult(val text: String, val autoStarted: Boolean)

@Stable
class ComposerDictationHandle internal constructor() {
    var uiState: VoiceInputUiState by mutableStateOf(VoiceInputUiState())
        internal set

    /** Whether an on-device recogniser exists (API 31+), for the privacy setting row. */
    var onDeviceRecognitionAvailable: Boolean by mutableStateOf(false)
        internal set

    internal val finalResultsFlow = MutableSharedFlow<DictationResult>(extraBufferCapacity = 4)

    /** Every committed dictation; [DictationResult.autoStarted] marks hands-free cycles. */
    val finalResults: SharedFlow<DictationResult> = finalResultsFlow.asSharedFlow()

    internal var micClickAction: () -> Unit = {}
    internal var startIfPermittedAction: () -> Boolean = { false }
    internal var cancelAction: (Boolean) -> Unit = {}

    /** User tapped the mic toggle: start (after the permission flow) or stop listening. */
    fun onMicClick() = micClickAction()

    /**
     * Hands-free start (voice mode "Listen after replies"). Never requests a permission: returns
     * false unless in-app recognition is available and `RECORD_AUDIO` is already granted.
     */
    fun startIfPermitted(): Boolean = startIfPermittedAction()

    /** Cancels recognition; [discardPartial] also removes the uncommitted partial text. */
    fun cancel(discardPartial: Boolean = false) = cancelAction(discardPartial)
}

/**
 * Owns a [SpeechDictationController] for the composer:
 * - `RECORD_AUDIO` is checked with `ContextCompat.checkSelfPermission` on every tap and requested
 *   in context through `ActivityResultContracts.RequestPermission`, with an educational dialog
 *   (with a cancel option) when `shouldShowRequestPermissionRationale` is true. A denial degrades
 *   to typing with a specific message; there is no Settings deep link and no automatic re-prompt.
 * - When no in-app recogniser exists but a system voice activity does, the mic launches
 *   `ACTION_RECOGNIZE_SPEECH` through `StartActivityForResult` (no permission needed).
 * - Partial results stream into [textFieldState] at the caret; the final result replaces them.
 * - Recognition is cancelled on `ON_STOP` and when [enabled] turns false; the recogniser is
 *   destroyed when this leaves composition.
 */
@Composable
fun rememberComposerDictation(
    textFieldState: TextFieldState,
    preferOnDevice: Boolean,
    enabled: Boolean,
    onFinalText: (text: String, autoStarted: Boolean) -> Unit = { _, _ -> }
): ComposerDictationHandle {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val activity: Activity? = LocalActivity.current
    val locale: Locale = LocalLocale.current.platformLocale
    val resources = LocalResources.current
    val currentPreferOnDevice by rememberUpdatedState(preferOnDevice)
    val currentOnFinalText by rememberUpdatedState(onFinalText)
    val currentTarget by rememberUpdatedState(textFieldState)
    val controller = remember(appContext) {
        SpeechDictationController(appContext) { currentPreferOnDevice }
    }
    val handle = remember { ComposerDictationHandle() }

    var availability by remember(controller) { mutableStateOf(controller.availability()) }
    var phase by remember { mutableStateOf(DictationPhase.Idle) }
    var level by remember { mutableFloatStateOf(0f) }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    var deniedThisSession by rememberSaveable { mutableStateOf(false) }
    var showRationale by rememberSaveable { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var insertion by remember { mutableStateOf<DictationInsertion?>(null) }
    var insertionTarget by remember { mutableStateOf<TextFieldState?>(null) }
    var lastPartial by remember { mutableStateOf("") }
    var autoStarted by remember { mutableStateOf(false) }

    val listeningText = stringResource(R.string.voice_status_listening)
    val processingText = stringResource(R.string.voice_status_processing)
    val deniedText = stringResource(R.string.voice_permission_denied)
    val stoppedText = stringResource(R.string.voice_error_stopped)

    fun errorMessage(error: DictationError, micMayBeOff: Boolean): String = when {
        error == DictationError.NoMatch && micMayBeOff -> resources.getString(R.string.voice_error_mic_hint)
        error == DictationError.LanguageUnavailable ->
            resources.getString(error.messageRes, locale.getDisplayLanguage(locale))
        else -> resources.getString(error.messageRes)
    }

    fun applyRecognized(text: String, final: Boolean) {
        val target = insertionTarget ?: return
        val tracker = insertion ?: return
        if (!final && text == lastPartial) return
        lastPartial = text
        val current = target.text.toString()
        val edit = if (final) tracker.applyFinal(current, text) else tracker.applyPartial(current, text)
        target.applyDictation(edit)
    }

    fun beginInApp(auto: Boolean) {
        val target = currentTarget
        statusMessage = null
        permissionDenied = false
        insertionTarget = target
        insertion = DictationInsertion(anchor = target.selection.max)
        lastPartial = ""
        autoStarted = auto
        controller.start(locale)
    }

    fun cancelDictation(discardPartial: Boolean) {
        controller.cancel()
        if (discardPartial) {
            val target = insertionTarget
            insertion?.discard(target?.text?.toString().orEmpty())?.let { target?.applyDictation(it) }
        }
        insertion = null
        insertionTarget = null
        phase = DictationPhase.Idle
        level = 0f
        if (!permissionDenied) statusMessage = null
    }

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            beginInApp(auto = false)
        } else {
            // "Accept the user's preference": no repeated prompts in this session.
            deniedThisSession = true
            permissionDenied = true
            statusMessage = deniedText
        }
    }
    val systemVoiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val recognized = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: return@rememberLauncherForActivityResult
        val target = currentTarget
        val edit = DictationInsertion(anchor = target.selection.max).applyFinal(target.text.toString(), recognized)
        target.applyDictation(edit)
        currentOnFinalText(recognized, false)
        handle.finalResultsFlow.tryEmit(DictationResult(recognized, autoStarted = false))
    }

    LaunchedEffect(controller) {
        controller.state.collect { state ->
            when (state) {
                DictationState.Idle -> Unit
                DictationState.Starting -> {
                    phase = DictationPhase.Starting
                }
                is DictationState.Listening -> {
                    if (phase != DictationPhase.Listening) statusMessage = listeningText
                    phase = DictationPhase.Listening
                    level = state.level
                    applyRecognized(state.partial, final = false)
                }
                is DictationState.Processing -> {
                    if (phase != DictationPhase.Processing) statusMessage = processingText
                    phase = DictationPhase.Processing
                    level = 0f
                    applyRecognized(state.partial, final = false)
                }
                is DictationState.Final -> {
                    applyRecognized(state.text, final = true)
                    val wasAuto = autoStarted
                    insertion = null
                    insertionTarget = null
                    phase = DictationPhase.Idle
                    level = 0f
                    statusMessage = null
                    controller.acknowledge()
                    currentOnFinalText(state.text, wasAuto)
                    handle.finalResultsFlow.tryEmit(DictationResult(state.text, wasAuto))
                }
                is DictationState.Error -> {
                    if (state.partial.isNotEmpty()) applyRecognized(state.partial, final = false)
                    // Keep any committed partial text; stop tracking the span.
                    insertion = null
                    insertionTarget = null
                    phase = DictationPhase.Idle
                    level = 0f
                    if (state.error == DictationError.PermissionDenied) permissionDenied = true
                    statusMessage = errorMessage(state.error, state.micMayBeOff)
                    controller.acknowledge()
                }
            }
        }
    }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { cancelDictation(discardPartial = false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        availability = controller.availability()
        handle.onDeviceRecognitionAvailable = controller.isOnDeviceRecognitionAvailable()
    }
    LaunchedEffect(enabled) {
        if (!enabled) cancelDictation(discardPartial = true)
    }

    handle.micClickAction = click@{
        if (!enabled) return@click
        when (phase) {
            DictationPhase.Starting, DictationPhase.Processing -> return@click
            DictationPhase.Listening -> {
                controller.stop()
                return@click
            }
            DictationPhase.Idle -> Unit
        }
        when (availability) {
            DictationAvailability.Unavailable -> Unit
            DictationAvailability.SystemActivityOnly -> {
                val intent = SpeechDictationController.buildRecognizerIntent(locale)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                try {
                    systemVoiceLauncher.launch(intent)
                } catch (_: ActivityNotFoundException) {
                    statusMessage = stoppedText
                }
            }
            DictationAvailability.InApp -> {
                val granted = hasMicPermission()
                val rationale = activity?.let {
                    ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
                } ?: false
                when (micPermissionStep(granted, rationale)) {
                    MicPermissionStep.Granted -> beginInApp(auto = false)
                    MicPermissionStep.ShowRationale -> showRationale = true
                    MicPermissionStep.Request -> if (deniedThisSession) {
                        permissionDenied = true
                        statusMessage = deniedText
                    } else {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
            }
        }
    }
    handle.startIfPermittedAction = start@{
        if (!enabled || phase != DictationPhase.Idle) return@start false
        if (availability != DictationAvailability.InApp || !hasMicPermission()) return@start false
        beginInApp(auto = true)
        true
    }
    handle.cancelAction = { discard -> cancelDictation(discard) }
    handle.uiState = VoiceInputUiState(
        availability = if (enabled) availability else DictationAvailability.Unavailable,
        phase = phase,
        level = level,
        permissionDenied = permissionDenied,
        // statusMessage is not saveable; after recreation a restored denial still explains itself.
        statusMessage = statusMessage ?: deniedText.takeIf { permissionDenied }
    )

    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false },
            title = { Text(stringResource(R.string.voice_permission_title)) },
            text = { Text(stringResource(R.string.voice_permission_body)) },
            confirmButton = {
                Button(onClick = {
                    showRationale = false
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text(stringResource(R.string.voice_permission_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { showRationale = false }) {
                    Text(stringResource(R.string.voice_permission_not_now))
                }
            }
        )
    }
    return handle
}

/**
 * Agent/session switch while listening (spec edge case "cancel, discard uncommitted partial").
 * When [draftKey] changes, or the chat leaves composition, recognition is cancelled and the
 * uncommitted partial is removed from the buffer being left. The cleaned text is then published
 * explicitly through the [publishDraft] captured for that draft. By the time the switch is
 * applied, that buffer's `snapshotFlow` sync has already been cancelled, so without this the
 * partial would remain in the previous conversation's saved draft. [onSwitch] runs afterwards
 * (it stops speech).
 *
 * Call it after [rememberComposerDictation] and `rememberVoiceMode`, so it is disposed before them.
 */
@Composable
fun DiscardDictationOnDraftSwitch(
    draftKey: String,
    dictation: ComposerDictationHandle,
    textFieldState: TextFieldState,
    publishDraft: (String) -> Unit,
    onSwitch: () -> Unit = {}
) {
    val currentOnSwitch by rememberUpdatedState(onSwitch)
    DisposableEffect(draftKey, textFieldState) {
        // Captured for this draft: after a switch these still point at the draft being left.
        val buffer = textFieldState
        val publish = publishDraft
        onDispose {
            val before = buffer.text.toString()
            dictation.cancel(discardPartial = true)
            val after = buffer.text.toString()
            if (after != before) publish(after)
            currentOnSwitch()
        }
    }
}
