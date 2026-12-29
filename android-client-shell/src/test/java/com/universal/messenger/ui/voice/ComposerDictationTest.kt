package com.universal.messenger.ui.voice

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.R
import com.universal.messenger.ui.input.rememberComposerTextFieldState
import com.universal.messenger.voice.DictationAvailability
import com.universal.messenger.voice.DictationPhase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ComposerDictationTest {
    @get:Rule
    val rule = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()

    @Before
    fun registerService() {
        val component = ComponentName("com.example.speech", "com.example.speech.Service")
        val pm = shadowOf(app.packageManager)
        pm.addServiceIfNotPresent(component)
        pm.addIntentFilterForService(component, IntentFilter(RecognitionService.SERVICE_INTERFACE))
    }

    @After
    fun reset() = ShadowSpeechRecognizer.reset()

    private fun results(text: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
    }

    private fun latest(): ShadowSpeechRecognizer = Shadow.extract(ShadowSpeechRecognizer.getLatestSpeechRecognizer())

    private fun setDictation(state: TextFieldState, finals: MutableList<Pair<String, Boolean>> = mutableListOf()): ComposerDictationHandle {
        lateinit var handle: ComposerDictationHandle
        rule.setContent {
            handle = rememberComposerDictation(
                textFieldState = state,
                preferOnDevice = false,
                enabled = true,
                onFinalText = { text, auto -> finals += text to auto }
            )
        }
        rule.waitForIdle()
        return handle
    }

    @Test
    fun grantedTapStreamsPartialsAndCommitsFinalAtCaret() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val state = TextFieldState("Schedule")
        val finals = mutableListOf<Pair<String, Boolean>>()
        val handle = setDictation(state, finals)
        assertEquals(DictationAvailability.InApp, handle.uiState.availability)

        rule.runOnIdle { handle.onMicClick() }
        rule.runOnIdle { latest().triggerOnReadyForSpeech(Bundle()) }
        rule.waitForIdle()
        assertEquals(DictationPhase.Listening, handle.uiState.phase)
        assertEquals("Listening…", handle.uiState.statusMessage)

        rule.runOnIdle { latest().triggerOnPartialResults(results("the deploy")) }
        rule.waitForIdle()
        assertEquals("Schedule the deploy", state.text.toString())

        rule.runOnIdle { latest().triggerOnPartialResults(results("the deploy for")) }
        rule.waitForIdle()
        assertEquals("Schedule the deploy for", state.text.toString())

        rule.runOnIdle {
            latest().triggerOnEndOfSpeech()
            latest().triggerOnResults(results("the deploy for Friday."))
        }
        rule.waitForIdle()
        assertEquals("Schedule the deploy for Friday.", state.text.toString())
        assertEquals(state.text.length, state.selection.max)
        assertEquals(DictationPhase.Idle, handle.uiState.phase)
        assertEquals(listOf("the deploy for Friday." to false), finals)
    }

    @Test
    fun cancelWithDiscardRemovesUncommittedPartial() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val state = TextFieldState("Hi")
        val handle = setDictation(state)
        rule.runOnIdle { handle.onMicClick() }
        rule.runOnIdle {
            latest().triggerOnReadyForSpeech(Bundle())
            latest().triggerOnPartialResults(results("there"))
        }
        rule.waitForIdle()
        assertEquals("Hi there", state.text.toString())
        rule.runOnIdle { handle.cancel(discardPartial = true) }
        rule.waitForIdle()
        assertEquals("Hi", state.text.toString())
        assertEquals(DictationPhase.Idle, handle.uiState.phase)
    }

    @Test
    fun errorKeepsCommittedPartialAndShowsMessage() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val state = TextFieldState()
        val handle = setDictation(state)
        rule.runOnIdle { handle.onMicClick() }
        rule.runOnIdle {
            latest().triggerOnReadyForSpeech(Bundle())
            latest().triggerOnPartialResults(results("half a"))
            latest().triggerOnError(SpeechRecognizer.ERROR_NETWORK)
        }
        rule.waitForIdle()
        assertEquals("half a", state.text.toString())
        assertEquals("Voice typing needs a connection right now", handle.uiState.statusMessage)
        assertFalse(handle.uiState.isActive)
    }

    @Test
    fun autoStartRequiresExistingPermission() {
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        val handle = setDictation(TextFieldState())
        rule.runOnIdle { assertFalse(handle.startIfPermitted()) }

        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        rule.runOnIdle { assertTrue(handle.startIfPermitted()) }
        rule.waitForIdle()
        assertEquals(DictationPhase.Starting, handle.uiState.phase)
    }

    @Test
    fun recognizerDestroyedWhenLeavingComposition() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        var show by mutableStateOf(true)
        var handle: ComposerDictationHandle? = null
        val state = TextFieldState()
        rule.setContent {
            if (show) {
                handle = rememberComposerDictation(textFieldState = state, preferOnDevice = false, enabled = true)
            }
        }
        rule.runOnIdle { handle!!.onMicClick() }
        val shadow = latest()
        assertFalse(shadow.isDestroyed)
        show = false
        rule.waitForIdle()
        assertTrue(shadow.isDestroyed)
    }

    @Test
    fun deniedExplanationSurvivesRecreation() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val tester = StateRestorationTester(rule)
        var handle: ComposerDictationHandle? = null
        val state = TextFieldState()
        tester.setContent {
            handle = rememberComposerDictation(textFieldState = state, preferOnDevice = false, enabled = true)
        }
        rule.runOnIdle { handle!!.onMicClick() }
        rule.runOnIdle { latest().triggerOnError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) }
        rule.waitForIdle()
        val denied = app.getString(R.string.voice_permission_denied)
        assertTrue(handle!!.uiState.permissionDenied)
        assertEquals(denied, handle!!.uiState.statusMessage)

        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()

        assertTrue(handle!!.uiState.permissionDenied)
        assertEquals(denied, handle!!.uiState.statusMessage)
    }

    @Test
    fun draftSwitchRemovesPartialFromTheDraftBeingLeft() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        val drafts = mutableStateMapOf("hermes:a" to "Hi")
        var key by mutableStateOf("hermes:a")
        var stops = 0
        lateinit var handle: ComposerDictationHandle
        rule.setContent {
            val publish = remember(key) {
                val draftKey = key
                { text: String -> drafts[draftKey] = text }
            }
            val state = rememberComposerTextFieldState(key, drafts[key].orEmpty(), publish)
            handle = rememberComposerDictation(textFieldState = state, preferOnDevice = false, enabled = true)
            DiscardDictationOnDraftSwitch(key, handle, state, publish, onSwitch = { stops++ })
        }
        rule.runOnIdle { handle.onMicClick() }
        rule.runOnIdle {
            latest().triggerOnReadyForSpeech(Bundle())
            latest().triggerOnPartialResults(results("there"))
        }
        rule.waitForIdle()
        // The partial is synced into the open conversation's draft while listening.
        assertEquals("Hi there", drafts["hermes:a"])

        key = "hermes:b"
        rule.waitForIdle()

        assertEquals("Hi", drafts["hermes:a"])
        assertEquals(null, drafts["hermes:b"])
        assertEquals(DictationPhase.Idle, handle.uiState.phase)
        assertEquals(1, stops)
    }
}
