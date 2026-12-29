package com.universal.messenger.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.screenshots.ScreenshotSupport.saveScreenshot
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.input.HermesInputBar
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.voice.DictationAvailability
import com.universal.messenger.prefs.VoiceSettings
import com.universal.messenger.ui.voice.VoiceBarStatus
import com.universal.messenger.ui.voice.VoiceSettingsGroup
import com.universal.messenger.ui.voice.VoiceStatusBar
import com.universal.messenger.voice.DictationPhase
import com.universal.messenger.voice.VoiceInputUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Robolectric renders of the T2 composer states (formatting toolbar, voice, rich content). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xxhdpi")
class ComposerScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(dark: Boolean, fontScale: Float = 1f, content: @Composable () -> Unit) {
        rule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.FontScale(fontScale)) {
                UniversalMessengerTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 16.dp)) { content() }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Composable
    private fun FormattingComposer(state: TextFieldState) {
        HermesInputBar(
            placeholder = "Message Hermes…",
            attachments = emptyList(),
            onRemoveAttachment = {},
            onSend = { _, _, _ -> },
            agentName = "Hermes",
            textFieldState = state
        )
    }

    private fun focusWithSelection() {
        rule.onNodeWithTag(ChatTestTags.ComposerField).performClick()
        rule.onNodeWithTag(ChatTestTags.ComposerField).performTextInputSelection(TextRange(7, 12))
        rule.waitForIdle()
    }

    @Test fun formattingLight() {
        show(dark = false) { FormattingComposer(TextFieldState("Ship **today**")) }
        focusWithSelection()
        rule.saveScreenshot("composer-formatting-light")
    }

    @Test fun formattingDark() {
        show(dark = true) { FormattingComposer(TextFieldState("Ship **today**")) }
        focusWithSelection()
        rule.saveScreenshot("composer-formatting-dark")
    }

    @Config(qualifiers = "w320dp-h640dp-xxhdpi")
    @Test fun formattingNarrowFontScale2() {
        show(dark = false, fontScale = 2f) { FormattingComposer(TextFieldState("Ship **today**")) }
        focusWithSelection()
        rule.saveScreenshot("composer-formatting-w320-font200")
    }

    @Test fun dropHoverLight() {
        show(dark = false) {
            HermesInputBar(
                placeholder = "Message Hermes…",
                attachments = emptyList(),
                onRemoveAttachment = {},
                onSend = { _, _, _ -> },
                agentName = "Hermes",
                textFieldState = TextFieldState(),
                acceptsRichContent = true,
                dragHoverPreview = true
            )
        }
        rule.saveScreenshot("composer-drop-hover-light")
    }

    @Composable
    private fun VoiceComposer(voice: VoiceInputUiState, text: String) {
        HermesInputBar(
            placeholder = "Message Hermes…",
            attachments = emptyList(),
            onRemoveAttachment = {},
            onSend = { _, _, _ -> },
            agentName = "Hermes",
            textFieldState = TextFieldState(text),
            voiceInput = voice
        )
    }

    private val dictating = VoiceInputUiState(
        availability = DictationAvailability.InApp,
        phase = DictationPhase.Listening,
        level = 0.6f,
        statusMessage = "Listening…"
    )

    @Test fun dictatingLight() {
        show(dark = false) { VoiceComposer(dictating, "Schedule the deploy for") }
        rule.saveScreenshot("composer-dictating-light")
    }

    @Test fun dictatingDark() {
        show(dark = true) { VoiceComposer(dictating, "Schedule the deploy for") }
        rule.saveScreenshot("composer-dictating-dark")
    }

    @Test fun micDeniedLight() {
        show(dark = false) {
            VoiceComposer(
                VoiceInputUiState(
                    availability = DictationAvailability.InApp,
                    permissionDenied = true,
                    statusMessage = "Microphone access is off, so voice typing is unavailable. " +
                        "You can keep typing or use your keyboard's voice input."
                ),
                ""
            )
        }
        rule.saveScreenshot("composer-mic-denied-light")
    }

    @Test fun voiceStatusSpeakingLight() {
        show(dark = false) {
            VoiceStatusBar(
                status = VoiceBarStatus.ReadingReply,
                voiceModeOn = false,
                agentName = "Hermes",
                onStop = {},
                onTurnOff = {}
            )
        }
        rule.saveScreenshot("voice-status-speaking-light")
    }

    @Test fun voiceStatusListeningDark() {
        show(dark = true) {
            VoiceStatusBar(
                status = VoiceBarStatus.Listening,
                voiceModeOn = true,
                agentName = "Hermes",
                onStop = {},
                onTurnOff = {}
            )
        }
        rule.saveScreenshot("voice-status-listening-dark")
    }

    @Test fun chatOptionsVoiceLight() {
        show(dark = false) {
            VoiceSettingsGroup(
                settings = VoiceSettings(voiceModeEnabled = true, autoListenAfterReply = true),
                onDeviceRecognitionAvailable = true,
                ttsUnavailableMessage = null,
                onUpdate = {},
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        rule.saveScreenshot("chat-options-voice-light")
    }
}
