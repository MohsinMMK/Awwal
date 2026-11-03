package com.universal.messenger.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.SendCooldownUi
import com.universal.messenger.prefs.GatewayCooldown
import com.universal.messenger.screenshots.ScreenshotSupport.saveScreenshot
import com.universal.messenger.ui.input.HermesInputBar
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Robolectric renders of the T6 connection-resilience states (light, dark, 200% font). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xxhdpi")
class ConnectionStatesScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(dark: Boolean, content: @Composable () -> Unit) {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = dark) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 16.dp)) { content() }
                }
            }
        }
        rule.waitForIdle()
    }

    @Composable
    private fun CooldownComposer() {
        HermesInputBar(
            placeholder = "Message Hermes…",
            attachments = emptyList(),
            text = "Can you try that again?",
            onRemoveAttachment = {},
            onSend = { _, _, _ -> },
            sendCooldown = SendCooldownUi(GatewayCooldown.Reason.RATE_LIMITED, 30_000, 12_000)
        )
    }

    @Test fun composerCooldownLight() { show(dark = false) { CooldownComposer() }; rule.saveScreenshot("composer-cooldown-light") }

    @Test fun composerCooldownDark() { show(dark = true) { CooldownComposer() }; rule.saveScreenshot("composer-cooldown-dark") }
}
