package com.universal.messenger.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class SpeechDictationControllerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private var preferOnDevice = false
    private val controller by lazy { SpeechDictationController(context) { preferOnDevice } }

    @After
    fun tearDown() {
        controller.release()
        ShadowSpeechRecognizer.reset()
    }

    private fun registerRecognitionService() {
        val component = ComponentName("com.example.speech", "com.example.speech.Service")
        val pm = shadowOf(context.packageManager)
        pm.addServiceIfNotPresent(component)
        pm.addIntentFilterForService(component, IntentFilter(RecognitionService.SERVICE_INTERFACE))
    }

    private fun registerVoiceActivity() {
        val component = ComponentName("com.example.voice", "com.example.voice.VoiceActivity")
        val pm = shadowOf(context.packageManager)
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { addCategory(Intent.CATEGORY_DEFAULT) }
        )
    }

    private fun latestShadow(): ShadowSpeechRecognizer =
        Shadow.extract(ShadowSpeechRecognizer.getLatestSpeechRecognizer())

    private fun results(vararg text: String) = Bundle().apply {
        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(*text))
    }

    @Test
    fun availabilityReflectsInstalledServices() {
        assertEquals(DictationAvailability.Unavailable, controller.availability())
        registerVoiceActivity()
        assertEquals(DictationAvailability.SystemActivityOnly, controller.availability())
        registerRecognitionService()
        assertEquals(DictationAvailability.InApp, controller.availability())
    }

    @Test
    fun startBuildsOfficialIntentAndStreamsStates() {
        registerRecognitionService()
        controller.start(Locale.US)
        assertEquals(DictationState.Starting, controller.state.value)

        val shadow = latestShadow()
        val intent = shadow.lastRecognizerIntent
        assertEquals(RecognizerIntent.LANGUAGE_MODEL_FREE_FORM, intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL))
        assertTrue(intent.getBooleanExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false))
        assertEquals(1, intent.getIntExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 0))
        assertEquals("en-US", intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertEquals(
            RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY,
            intent.getStringExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING)
        )
        assertFalse(intent.hasExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE))

        shadow.triggerOnReadyForSpeech(Bundle())
        assertEquals(DictationState.Listening("", 0f), controller.state.value)

        shadow.triggerOnRmsChanged(4f)
        val listening = controller.state.value as DictationState.Listening
        assertEquals(0.5f, listening.level, 0.001f)

        shadow.triggerOnPartialResults(results("hel"))
        assertEquals("hel", (controller.state.value as DictationState.Listening).partial)

        shadow.triggerOnEndOfSpeech()
        assertEquals(DictationState.Processing("hel"), controller.state.value)

        shadow.triggerOnResults(results("Hello."))
        assertEquals(DictationState.Final("Hello."), controller.state.value)
        controller.acknowledge()
        assertEquals(DictationState.Idle, controller.state.value)
    }

    @Test
    fun formattingExtraOnlyOnApi33Plus() {
        val old = SpeechDictationController.buildRecognizerIntent(Locale.UK, sdkInt = 32)
        assertFalse(old.hasExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING))
        assertEquals("en-GB", old.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
    }

    @Test
    fun smallLevelChangesAreThrottled() {
        registerRecognitionService()
        controller.start(Locale.US)
        val shadow = latestShadow()
        shadow.triggerOnReadyForSpeech(Bundle())
        shadow.triggerOnRmsChanged(4f)
        shadow.triggerOnRmsChanged(4.3f) // Δ level 0.025 < 0.05
        assertEquals(0.5f, (controller.state.value as DictationState.Listening).level, 0.001f)
    }

    @Test
    fun errorsMapAndRepeatedSilentNoMatchHintsAtMicToggle() {
        registerRecognitionService()
        controller.start(Locale.US)
        latestShadow().triggerOnError(SpeechRecognizer.ERROR_NO_MATCH)
        assertEquals(DictationState.Error(DictationError.NoMatch, micMayBeOff = false), controller.state.value)
        controller.acknowledge()

        controller.start(Locale.US)
        latestShadow().triggerOnError(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
        assertEquals(DictationState.Error(DictationError.NoMatch, micMayBeOff = true), controller.state.value)
        controller.acknowledge()

        controller.start(Locale.US)
        latestShadow().triggerOnError(SpeechRecognizer.ERROR_NETWORK)
        assertEquals(DictationState.Error(DictationError.Network), controller.state.value)
    }

    @Test
    fun tapsAreIgnoredWhileStartingOrProcessing() {
        registerRecognitionService()
        controller.start(Locale.US)
        val first = ShadowSpeechRecognizer.getLatestSpeechRecognizer()
        val firstIntent = latestShadow().lastRecognizerIntent
        controller.start(Locale.FRANCE)
        assertEquals(first, ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertEquals(firstIntent, latestShadow().lastRecognizerIntent)
    }

    @Test
    fun cancelReturnsToIdleAndReleaseDestroys() {
        registerRecognitionService()
        controller.start(Locale.US)
        val shadow = latestShadow()
        controller.cancel()
        assertEquals(DictationState.Idle, controller.state.value)
        controller.release()
        assertTrue(shadow.isDestroyed)
    }

    @Test
    fun onDevicePreferenceCreatesOnDeviceRecognizer() {
        registerRecognitionService()
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        preferOnDevice = true
        assertTrue(controller.isOnDeviceRecognitionAvailable())
        controller.start(Locale.US)
        assertTrue(controller.isUsingOnDeviceRecognizer)
        latestShadow().triggerOnError(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)
        assertEquals(DictationState.Error(DictationError.LanguageUnavailable), controller.state.value)
    }

    @Test
    fun defaultRecognizerWhenPreferenceOff() {
        registerRecognitionService()
        ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(true)
        controller.start(Locale.US)
        assertFalse(controller.isUsingOnDeviceRecognizer)
    }

    @Test
    fun blankFinalResultIsNoMatch() {
        registerRecognitionService()
        controller.start(Locale.US)
        latestShadow().triggerOnResults(results(""))
        assertTrue(controller.state.value is DictationState.Error)
        assertNull((controller.state.value as? DictationState.Final))
    }
}
