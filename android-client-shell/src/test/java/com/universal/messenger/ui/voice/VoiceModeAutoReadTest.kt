package com.universal.messenger.ui.voice

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.os.Bundle
import android.media.AudioManager
import android.os.Looper
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.StreamingState
import com.universal.messenger.prefs.VoiceSettings
import com.universal.messenger.ui.chat.ChatMessageAuthor
import com.universal.messenger.ui.chat.ChatMessageUi
import com.universal.messenger.ui.chat.ChatShell
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.chat.voiceAutoSendAllowed
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.voice.SpeechPlaybackController
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(AndroidJUnit4::class)
// NATIVE graphics: the long-press DropdownMenu draws vector icons, which LEGACY cannot rasterise.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class VoiceModeAutoReadTest {
    @get:Rule
    val rule = createComposeRule()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private var streaming by mutableStateOf<StreamingState>(StreamingState.Idle)
    private var session by mutableStateOf("hermes:s1")
    private var settings by mutableStateOf(VoiceSettings(voiceModeEnabled = true))
    private var canSubmit = true
    private val autoSent = mutableListOf<String>()
    private lateinit var composer: TextFieldState
    private lateinit var voiceMode: VoiceModeHandle

    @Before
    fun setUp() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.getDefault())
    }

    @After
    fun tearDown() {
        ShadowTextToSpeech.reset()
        ShadowSpeechRecognizer.reset()
    }

    private fun ttsShadow() = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())

    private fun setVoiceMode() {
        rule.setContent {
            composer = remember { TextFieldState() }
            val dictation = rememberComposerDictation(composer, preferOnDevice = false, enabled = true)
            voiceMode = rememberVoiceMode(
                settings = settings,
                onUpdateSettings = { settings = it(settings) },
                streamingState = streaming,
                sessionKey = session,
                latestAgentIndex = 1,
                dictation = dictation,
                composerState = composer,
                canSubmit = { canSubmit },
                onAutoSend = { autoSent += it }
            )
        }
        rule.runOnIdle { ttsShadow().onInitListener.onInit(TextToSpeech.SUCCESS) }
        rule.waitForIdle()
    }

    @Test
    fun completedRunIsSpoken() {
        setVoiceMode()
        streaming = StreamingState.Streaming("H")
        rule.waitForIdle()
        streaming = StreamingState.Done("**Hi** there")
        rule.waitForIdle()
        assertEquals("Hi there", ttsShadow().lastSpokenText)
    }

    @Test
    fun restoredDoneIsNotSpoken() {
        setVoiceMode()
        streaming = StreamingState.Done("Old reply")
        rule.waitForIdle()
        assertNull(ttsShadow().lastSpokenText)
    }

    @Test
    fun sessionChangeMidStreamIsNotSpoken() {
        setVoiceMode()
        streaming = StreamingState.Streaming("H")
        rule.waitForIdle()
        session = "hermes:s2"
        rule.waitForIdle()
        streaming = StreamingState.Done("Hi")
        rule.waitForIdle()
        assertNull(ttsShadow().lastSpokenText)
    }

    @Test
    fun voiceModeOffDoesNotAutoRead() {
        settings = VoiceSettings()
        setVoiceMode()
        streaming = StreamingState.Streaming("H")
        rule.waitForIdle()
        streaming = StreamingState.Done("Hi")
        rule.waitForIdle()
        assertNull(ttsShadow().lastSpokenText)
    }

    @Test
    fun stopStopsSpeech() {
        setVoiceMode()
        rule.runOnIdle {
            voiceMode.readAloud("agent-1", "A long reply.")
            assertEquals("A long reply.", ttsShadow().lastSpokenText)
            voiceMode.stop()
        }
        assertTrue(ttsShadow().isStopped)
    }

    private lateinit var playback: SpeechPlaybackController

    /** ChatShell wired exactly like ChatIntegrationRoute: touch, Read aloud and Stop go to voice mode. */
    private fun setChatWithVoiceMode() {
        rule.setContent {
            UniversalMessengerTheme {
                composer = remember { TextFieldState() }
                val dictation = rememberComposerDictation(composer, preferOnDevice = false, enabled = true)
                voiceMode = rememberVoiceMode(
                    settings = settings,
                    onUpdateSettings = { settings = it(settings) },
                    streamingState = streaming,
                    sessionKey = session,
                    latestAgentIndex = 0,
                    dictation = dictation,
                    composerState = composer,
                    canSubmit = { canSubmit },
                    onAutoSend = { autoSent += it },
                    playbackFactory = { context -> SpeechPlaybackController(context).also { playback = it } }
                )
                ChatShell(
                    activeAgentName = "Hermes",
                    messages = listOf(
                        ChatMessageUi("agent-1", ChatMessageAuthor.Assistant, "Hello there", "now", authorLabel = "Helper")
                    ),
                    listState = rememberLazyListState(),
                    onUserInteraction = voiceMode::stop,
                    onReadAloud = { message -> voiceMode.readAloud(message.id, message.text) },
                    speakingMessageId = voiceMode.speakingKey,
                    onStopReading = voiceMode::stop
                )
            }
        }
        rule.runOnIdle { ttsShadow().onInitListener.onInit(TextToSpeech.SUCCESS) }
        rule.waitForIdle()
        // Robolectric's TTS shadow "finishes" every utterance on the next looper idle; detach the
        // progress listener so playback stays in Speaking like a real, still-talking engine.
        rule.runOnIdle { ShadowTextToSpeech.getLastTextToSpeechInstance().setOnUtteranceProgressListener(null) }
    }

    private fun readAloudAndAssertSpeaking() {
        rule.runOnIdle { voiceMode.readAloud("agent-1", "Hello there") }
        rule.waitForIdle()
        assertEquals("Hello there", ttsShadow().lastSpokenText)
        assertEquals("agent-1", voiceMode.speakingKey)
        assertFalse(ttsShadow().isStopped)
    }

    @Test
    fun touchOnTimelineStopsSpeechAndAbandonsFocus() {
        setChatWithVoiceMode()
        readAloudAndAssertSpeaking()

        rule.onNodeWithTag(ChatTestTags.Timeline).performTouchInput {
            down(center)
            up()
        }
        rule.waitForIdle()

        assertTrue(ttsShadow().isStopped)
        assertSame(
            playback.focusRequest,
            shadowOf(app.getSystemService(AudioManager::class.java)).lastAbandonedAudioFocusRequest
        )
        assertNull(voiceMode.speakingKey)
    }

    // Long-presses target the author label: it is outside the SelectionContainer, so no text
    // selection magnifier opens (Robolectric cannot create its surface).
    @Test
    fun longPressOnSpeakingBubbleOffersStopReading() {
        setChatWithVoiceMode()
        readAloudAndAssertSpeaking()

        rule.onNodeWithText("Helper").performTouchInput { longClick() }
        rule.waitForIdle()

        // The touch itself stopped speech, but the menu still reflects the bubble that was speaking.
        assertTrue(ttsShadow().isStopped)
        rule.onNodeWithText("Stop reading").assertExists().performClick()
        rule.waitForIdle()
        assertNull(voiceMode.speakingKey)
        assertEquals(listOf("Hello there"), ttsShadow().spokenTextList)
    }

    @Test
    fun longPressOnSilentBubbleOffersReadAloud() {
        setChatWithVoiceMode()
        rule.onNodeWithText("Helper").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText("Read aloud").assertExists().performClick()
        rule.waitForIdle()
        assertEquals("Hello there", ttsShadow().lastSpokenText)
        assertEquals("agent-1", voiceMode.speakingKey)
    }

    private fun registerRecognizerAndGrant() {
        val component = ComponentName("com.example.speech", "com.example.speech.Service")
        val pm = shadowOf(app.packageManager)
        pm.addServiceIfNotPresent(component)
        pm.addIntentFilterForService(component, IntentFilter(RecognitionService.SERVICE_INTERFACE))
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
    }

    /** Speaks an auto-read reply, lets it finish, and returns the auto-listen recogniser shadow. */
    private fun completeReplyAndAutoListen(): ShadowSpeechRecognizer? {
        streaming = StreamingState.Streaming("H")
        rule.waitForIdle()
        streaming = StreamingState.Done("Hi")
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        rule.waitForIdle()
        return ShadowSpeechRecognizer.getLatestSpeechRecognizer()?.let { Shadow.extract(it) }
    }

    private fun dictate(recognizer: ShadowSpeechRecognizer, text: String) {
        rule.runOnIdle {
            recognizer.triggerOnReadyForSpeech(Bundle())
            recognizer.triggerOnResults(
                Bundle().apply { putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text)) }
            )
        }
        rule.waitForIdle()
    }

    @Test
    fun handsFreeDictationIsSentWhenComposerCanSubmit() {
        registerRecognizerAndGrant()
        settings = VoiceSettings(voiceModeEnabled = true, autoListenAfterReply = true, autoSendDictation = true)
        setVoiceMode()
        dictate(completeReplyAndAutoListen()!!, "Deploy to staging")
        assertEquals(listOf("Deploy to staging"), autoSent)
        assertEquals("", composer.text.toString())
    }

    @Test
    fun cooldownKeepsDictatedTextAndSendsNothing() {
        registerRecognizerAndGrant()
        settings = VoiceSettings(voiceModeEnabled = true, autoListenAfterReply = true, autoSendDictation = true)
        canSubmit = false
        setVoiceMode()
        dictate(completeReplyAndAutoListen()!!, "Deploy to staging")
        assertTrue(autoSent.isEmpty())
        assertEquals("Deploy to staging", composer.text.toString())
        assertEquals(VoiceBarStatus.DictationReady, voiceMode.status)
    }

    @Test
    fun updateGateKeepsDictatedTextAndSendsNothing() {
        registerRecognizerAndGrant()
        settings = VoiceSettings(voiceModeEnabled = true, autoListenAfterReply = true, autoSendDictation = true)
        // Same gate ChatIntegrationRoute passes when an app update blocks new runs.
        canSubmit = voiceAutoSendAllowed(
            composerEnabled = true,
            streamingState = StreamingState.Idle,
            cooldownActive = false,
            hasAttachments = false,
            newRunsBlocked = true
        )
        setVoiceMode()
        dictate(completeReplyAndAutoListen()!!, "Deploy to staging")
        assertTrue(autoSent.isEmpty())
        assertEquals("Deploy to staging", composer.text.toString())
        assertEquals(VoiceBarStatus.DictationReady, voiceMode.status)
    }

    @Test
    fun autoSendGateMirrorsComposerAndUpdateGate() {
        fun allowed(
            enabled: Boolean = true,
            streaming: StreamingState = StreamingState.Done("ok"),
            cooldown: Boolean = false,
            attachments: Boolean = false,
            blocked: Boolean = false
        ) = voiceAutoSendAllowed(enabled, streaming, cooldown, attachments, blocked)
        assertTrue(allowed())
        assertFalse(allowed(enabled = false))
        assertFalse(allowed(streaming = StreamingState.Streaming("H")))
        assertFalse(allowed(cooldown = true))
        assertFalse(allowed(attachments = true))
        assertFalse(allowed(blocked = true))
    }

    @Test
    fun slashCommandsAreNeverAutoSent() {
        registerRecognizerAndGrant()
        settings = VoiceSettings(voiceModeEnabled = true, autoListenAfterReply = true, autoSendDictation = true)
        setVoiceMode()
        dictate(completeReplyAndAutoListen()!!, "/reset everything")
        assertTrue(autoSent.isEmpty())
        assertEquals("/reset everything", composer.text.toString())
    }

    @Test
    fun autoListenWithoutPermissionShowsHint() {
        shadowOf(app).denyPermissions(Manifest.permission.RECORD_AUDIO)
        settings = VoiceSettings(voiceModeEnabled = true, autoListenAfterReply = true)
        setVoiceMode()
        completeReplyAndAutoListen()
        assertEquals(VoiceBarStatus.MicUnavailable, voiceMode.status)
    }
}
