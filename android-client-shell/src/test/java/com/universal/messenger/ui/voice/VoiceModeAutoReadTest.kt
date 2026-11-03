package com.universal.messenger.ui.voice

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.os.Bundle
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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.StreamingState
import com.universal.messenger.prefs.VoiceSettings
import com.universal.messenger.ui.chat.ChatMessageAuthor
import com.universal.messenger.ui.chat.ChatMessageUi
import com.universal.messenger.ui.chat.ChatShell
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(AndroidJUnit4::class)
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

    @Test
    fun touchOnTimelineReportsUserInteraction() {
        var interactions = 0
        rule.setContent {
            UniversalMessengerTheme {
                ChatShell(
                    activeAgentName = "Hermes",
                    messages = listOf(ChatMessageUi("agent-1", ChatMessageAuthor.Assistant, "Hello", "now")),
                    listState = rememberLazyListState(),
                    onUserInteraction = { interactions++ }
                )
            }
        }
        rule.onNodeWithTag(ChatTestTags.Timeline).performTouchInput {
            down(center)
            up()
        }
        rule.waitForIdle()
        assertTrue(interactions >= 1)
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
