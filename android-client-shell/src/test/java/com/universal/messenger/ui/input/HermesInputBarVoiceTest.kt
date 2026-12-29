package com.universal.messenger.ui.input

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.voice.DictationAvailability
import com.universal.messenger.voice.DictationPhase
import com.universal.messenger.voice.VoiceInputUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class HermesInputBarVoiceTest {
    @get:Rule
    val rule = createComposeRule()

    private val listening = VoiceInputUiState(
        availability = DictationAvailability.InApp,
        phase = DictationPhase.Listening,
        level = 0.6f,
        statusMessage = "Listening…"
    )

    private fun setComposer(voice: VoiceInputUiState, state: TextFieldState = TextFieldState(), onMic: () -> Unit = {}) {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                HermesInputBar(
                    placeholder = "Message Hermes…",
                    attachments = emptyList(),
                    onRemoveAttachment = {},
                    onSend = { _, _, _ -> },
                    textFieldState = state,
                    voiceInput = voice,
                    onMicClick = onMic
                )
            }
        }
    }

    @Test
    fun micHiddenWhenUnavailable() {
        setComposer(VoiceInputUiState(availability = DictationAvailability.Unavailable))
        rule.onNodeWithTag(ChatTestTags.MicButton).assertDoesNotExist()
    }

    @Test
    fun micVisibleAndClickableWhenAvailable() {
        var clicks = 0
        setComposer(VoiceInputUiState(availability = DictationAvailability.InApp), onMic = { clicks++ })
        rule.onNodeWithTag(ChatTestTags.MicButton).assertIsOff().performClick()
        assertEquals(1, clicks)
        val config = rule.onNodeWithTag(ChatTestTags.MicButton).fetchSemanticsNode().config
        assertEquals("Off", config.getOrNull(SemanticsProperties.StateDescription))
        assertEquals(listOf("Voice typing"), config.getOrNull(SemanticsProperties.ContentDescription))
    }

    @Test
    fun listeningIsCheckedWithStateDescription() {
        setComposer(listening)
        rule.onNodeWithTag(ChatTestTags.MicButton).assertIsOn()
        val config = rule.onNodeWithTag(ChatTestTags.MicButton).fetchSemanticsNode().config
        assertEquals("Listening", config.getOrNull(SemanticsProperties.StateDescription))
    }

    @Test
    fun fieldIsReadOnlyWhileActive() {
        val state = TextFieldState("Schedule")
        setComposer(listening, state)
        val config = rule.onNodeWithTag(ChatTestTags.ComposerField).fetchSemanticsNode().config
        // Read-only text fields expose no SetText action, so neither IME nor tests can type.
        assertEquals(false, config.getOrNull(SemanticsProperties.IsEditable))
        assertEquals(null, config.getOrNull(SemanticsActions.SetText))
        assertEquals("Schedule", state.text.toString())
    }

    @Test
    fun statusLineIsPoliteLiveRegion() {
        setComposer(listening)
        val config = rule.onNodeWithTag(ChatTestTags.VoiceStatus).fetchSemanticsNode().config
        assertEquals(LiveRegionMode.Polite, config.getOrNull(SemanticsProperties.LiveRegion))
    }

    @Test
    fun formattingToolbarHiddenWhileDictating() {
        setComposer(listening)
        rule.onNodeWithTag(ChatTestTags.ComposerField).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(ChatTestTags.FormattingToolbar).assertDoesNotExist()
    }
}
