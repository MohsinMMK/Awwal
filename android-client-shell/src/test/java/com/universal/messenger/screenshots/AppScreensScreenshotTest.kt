package com.universal.messenger.screenshots

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.screenshots.ScreenshotSupport.saveScreenshot
import com.universal.messenger.ui.navigation.AwwalNavHost
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.AwwalSetupState
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xxhdpi")
class AppScreensScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun showApp(
        dark: Boolean,
        dynamicColor: Boolean = false,
        initial: ChatUiState = ScreenshotSupport.seededState()
    ) {
        var state by mutableStateOf(initial)
        rule.setContent {
            UniversalMessengerTheme(darkTheme = dark, dynamicColor = dynamicColor) {
                AwwalNavHost(
                    uiState = state,
                    accountSetupState = AwwalSetupState(),
                    googleSignInConfigured = false,
                    onAccountSetupIntent = {},
                    onGoogleSignIn = {},
                    onCopyInstallationCommand = {},
                    onIntent = { intent ->
                        if (intent is ChatIntent.OpenChat) {
                            state = state.copy(
                                activeAgentId = intent.agentId,
                                activeSessionId = intent.sessionId ?: "s1"
                            )
                        }
                    },
                    onUnlockVault = {},
                    dynamicColorSupported = true
                )
            }
        }
        rule.waitForIdle()
    }

    private fun openTab(label: String) = rule.onNode(hasText(label) and isSelectable()).performClick()

    @Test fun homeLight() { showApp(dark = false); rule.saveScreenshot("home-light") }

    @Test fun homeDark() { showApp(dark = true); rule.saveScreenshot("home-dark") }

    @Test fun agentsLight() { showApp(dark = false); openTab("Agents"); rule.saveScreenshot("agents-light") }

    @Test fun settingsDark() { showApp(dark = true); openTab("Settings"); rule.saveScreenshot("settings-dark") }

    @Test fun chatLight() {
        showApp(dark = false)
        rule.onNode(hasText("Deployment finished", substring = true) and hasClickAction()).performClick()
        rule.saveScreenshot("chat-light")
    }

    @Test fun settingsAppearanceLight() {
        showApp(dark = false)
        openTab("Settings")
        rule.onNodeWithTag("settings-list").performScrollToNode(hasText("Dynamic color"))
        rule.saveScreenshot("settings-appearance-light")
    }

    @Test fun homeDynamicColorLight() {
        showApp(dark = false, dynamicColor = true)
        rule.saveScreenshot("home-dynamic-color-light")
    }

    @Test fun homeRefreshingDark() {
        showApp(
            dark = true,
            initial = ScreenshotSupport.seededState().copy(
                inboxRefresh = com.universal.messenger.viewmodel.RefreshUiState(refreshing = true)
            )
        )
        rule.saveScreenshot("home-refreshing-dark")
    }

    @Test fun agentsRefreshErrorLight() {
        showApp(
            dark = false,
            initial = ScreenshotSupport.seededState().copy(
                agentsRefresh = com.universal.messenger.viewmodel.RefreshUiState(
                    error = "No connection to the Gateway",
                    errorSerial = 1
                )
            )
        )
        openTab("Agents")
        rule.saveScreenshot("agents-refresh-error-light")
    }
}
