package com.universal.messenger.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.Locale
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class SpeechPlaybackControllerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private lateinit var controller: SpeechPlaybackController

    @Before
    fun setUp() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.US)
        controller = SpeechPlaybackController(context, locale = { Locale.US })
    }

    @After
    fun tearDown() {
        controller.shutdown()
        ShadowTextToSpeech.reset()
    }

    private fun ttsShadow() = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())

    private fun init(status: Int = TextToSpeech.SUCCESS) {
        ttsShadow().onInitListener.onInit(status)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun unusableBeforeInitAndUnavailableOnFailure() {
        assertEquals(PlaybackState.Initializing, controller.state.value)
        assertFalse(controller.speak("m1", "Hello"))
        init(TextToSpeech.ERROR)
        assertEquals(PlaybackState.Unavailable(PlaybackState.Unavailable.Reason.Engine), controller.state.value)
    }

    @Test
    fun missingLanguageIsUnavailable() {
        controller.shutdown()
        ShadowTextToSpeech.reset()
        controller = SpeechPlaybackController(context, locale = { Locale.forLanguageTag("ur-PK") })
        init()
        assertEquals(PlaybackState.Unavailable(PlaybackState.Unavailable.Reason.Language), controller.state.value)
    }

    @Test
    fun speakRequestsTransientMayDuckFocusWithAssistantSpeechAttributes() {
        init()
        assertEquals(PlaybackState.Ready, controller.state.value)
        assertTrue(controller.speak("m1", "Gateway is healthy."))

        val request = shadowOf(audioManager).lastAudioFocusRequest
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, request.durationHint)
        val focus = request.audioFocusRequest
        assertSame(controller.focusRequest, focus)
        assertEquals(AudioAttributes.USAGE_ASSISTANT, focus.audioAttributes.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SPEECH, focus.audioAttributes.contentType)
        assertTrue(focus.willPauseWhenDucked())
        assertFalse(focus.acceptsDelayedFocusGain())

        assertEquals("Gateway is healthy.", ttsShadow().lastSpokenText)
        assertEquals(TextToSpeech.QUEUE_FLUSH, ttsShadow().queueMode)
        assertEquals(PlaybackState.Speaking("m1"), controller.state.value)
    }

    @Test
    fun longTextIsChunkedFlushThenAdd() {
        init()
        val sentence = "This sentence is exactly long enough to need chunking soon. "
        val text = sentence.repeat(TextToSpeech.getMaxSpeechInputLength() / sentence.length + 2).trim()
        assertTrue(controller.speak("long", text))
        val spoken = ttsShadow().spokenTextList
        assertTrue(spoken.size >= 2)
        assertTrue(spoken.all { it.length <= TextToSpeech.getMaxSpeechInputLength() })
        assertEquals(TextToSpeech.QUEUE_ADD, ttsShadow().queueMode)
    }

    @Test
    fun focusDeniedSpeaksNothing() {
        init()
        shadowOf(audioManager).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        assertFalse(controller.speak("m1", "Hello"))
        assertNull(ttsShadow().lastSpokenText)
        assertEquals(PlaybackState.FocusDenied, controller.state.value)
    }

    @Test
    fun focusLossStopsAndAbandonsSameRequest() {
        init()
        controller.speak("m1", "Hello there.")
        val listener = shadowOf(audioManager).lastAudioFocusRequest.listener
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(ttsShadow().isStopped)
        assertSame(controller.focusRequest, shadowOf(audioManager).lastAbandonedAudioFocusRequest)
        assertEquals(PlaybackState.Ready, controller.state.value)
    }

    @Test
    fun lastChunkDoneAbandonsFocusAndEmitsCompleted() = runTest(UnconfinedTestDispatcher()) {
        init()
        val completed = mutableListOf<String>()
        val job = launch { controller.completed.toList(completed) }
        controller.speak("m1", "Hello there.")
        // Robolectric's TTS shadow posts onStart/onDone to the main looper.
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("m1"), completed)
        assertSame(controller.focusRequest, shadowOf(audioManager).lastAbandonedAudioFocusRequest)
        assertEquals(PlaybackState.Ready, controller.state.value)
        job.cancel()
    }

    @Test
    fun stopDoesNotEmitCompleted() = runTest(UnconfinedTestDispatcher()) {
        init()
        val completed = mutableListOf<String>()
        val job = launch { controller.completed.toList(completed) }
        controller.speak("m1", "Hello there.")
        controller.stop()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(completed.isEmpty())
        assertTrue(ttsShadow().isStopped)
        job.cancel()
    }

    @Test
    fun shutdownReleasesEngine() {
        init()
        controller.shutdown()
        assertTrue(ttsShadow().isShutdown)
        assertEquals(PlaybackState.Unavailable(PlaybackState.Unavailable.Reason.Engine), controller.state.value)
    }

    @Test
    fun midQueueChunkErrorFlushesQueueAndAbandonsFocus() = runTest(UnconfinedTestDispatcher()) {
        init()
        val completed = mutableListOf<String>()
        val job = launch { controller.completed.toList(completed) }
        val sentence = "This sentence is exactly long enough to need chunking soon. "
        val text = sentence.repeat(TextToSpeech.getMaxSpeechInputLength() / sentence.length + 2).trim()
        assertTrue(controller.speak("long", text))
        assertTrue(ttsShadow().spokenTextList.size >= 2)
        assertFalse(ttsShadow().isStopped)

        // The engine reports a synthesis error on chunk 0 (first speak → generation 1).
        ttsShadow().utteranceProgressListener.onError("long#1#0", TextToSpeech.ERROR_SYNTHESIS)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue("remaining chunks are flushed", ttsShadow().isStopped)
        assertSame(controller.focusRequest, shadowOf(audioManager).lastAbandonedAudioFocusRequest)
        assertEquals(PlaybackState.Ready, controller.state.value)
        assertTrue(completed.isEmpty())
        job.cancel()
    }
}
