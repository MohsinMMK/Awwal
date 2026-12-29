package com.universal.messenger.screenshots

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.screenshots.ScreenshotSupport.saveNodeScreenshot
import com.universal.messenger.screenshots.ScreenshotSupport.saveScreenshot
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.universal.messenger.ui.navigation.AwwalNavHost
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.AwwalSetupState
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import org.junit.Rule
import org.junit.Assert.assertTrue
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
                        if (intent is ChatIntent.SetSessionArchived) {
                            state = state.copy(
                                inboxSummaries = state.inboxSummaries.map {
                                    if (it.agentId == intent.agentId && it.sessionId == intent.sessionId) {
                                        it.copy(archived = intent.archived)
                                    } else {
                                        it
                                    }
                                }
                            )
                        }
                        if (intent is ChatIntent.OpenChat) {
                            state = state.copy(
                                activeAgentId = intent.agentId,
                                activeSessionId = intent.sessionId ?: "s1"
                            )
                        }
                    },
                    onUnlockVault = {},
                    dynamicColorSupported = true,
                    canPinShortcuts = true
                )
            }
        }
        rule.waitForIdle()
    }

    private fun openTab(label: String) = rule.onNode(hasText(label) and isSelectable()).performClick()

    @Test fun homeLight() { showApp(dark = false); rule.saveScreenshot("home-light") }

    @Test fun homeDark() { showApp(dark = true); rule.saveScreenshot("home-dark") }

    @Test fun agentsListLight() {
        showApp(
            dark = false,
            initial = ScreenshotSupport.seededState().copy(
                agentAliases = mapOf("openclaw" to "Research claw"),
                defaultAgentId = "hermes"
            )
        )
        openTab("Agents")
        rule.saveScreenshot("agents-list-light")
    }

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

    /** T4-F3: Settings → Chat → "Show message previews in widget". */
    @Test fun settingsWidgetPreviewsDark() {
        showApp(dark = true)
        openTab("Settings")
        rule.onNodeWithTag("settings-list").performScrollToNode(hasText("Show message previews in widget"))
        rule.saveScreenshot("settings-widget-previews-dark")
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

    /** T4-F2: Home row menu with "Add to Home screen"; the DropdownMenu popup window is the render. */
    private fun showRowMenu(dark: Boolean, name: String) {
        showApp(dark = dark)
        rule.onAllNodesWithContentDescription("Conversation actions")[0].performClick()
        rule.onNodeWithText("Add to Home screen").assertExists()
        // A failed popup capture must fail the test: the required render is the open menu.
        val file = rule.saveNodeScreenshot(name, rule.onNode(isPopup()))
        assertTrue("Missing render ${file.path}", file.isFile && file.length() > 0)
    }

    @Test fun homeRowMenuAddToHomeScreenLight() = showRowMenu(dark = false, name = "home_row_menu_add_to_home_screen-light")

    @Test fun homeRowMenuAddToHomeScreenDark() = showRowMenu(dark = true, name = "home_row_menu_add_to_home_screen-dark")

    @Test fun homeArchiveUndoLight() {
        showApp(dark = false)
        rule.onNodeWithTag("inbox-row-hermes:s2").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.saveScreenshot("home-archive-undo-light")
    }

    @Test fun homeSwipeArchiveDark() {
        showApp(dark = true)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("inbox-row-hermes:s2").performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(-width * 0.45f, 0f))
        }
        rule.mainClock.advanceTimeBy(500)
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        java.io.File(
            System.getProperty("awwal.renderDir") ?: "build/outputs/renders",
            "home-swipe-archive-dark.png"
        ).outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        rule.onNodeWithTag("inbox-row-hermes:s2").performTouchInput { up() }
        rule.mainClock.autoAdvance = true
    }

    private fun showAgentDetails(dark: Boolean) {
        val agent = ScreenshotSupport.seededState().availableAgents.first().copy(
            capabilities = "chat,commands,approvals,sessions,tools,memory,vision",
            validatedAt = 1_793_000_000_000L - 120_000
        )
        rule.setContent {
            UniversalMessengerTheme(darkTheme = dark) {
                androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow) {
                    com.universal.messenger.ui.shell.AgentDetailsContent(
                        agent = agent,
                        details = com.universal.messenger.viewmodel.AgentDetailsUiState(
                            agentId = agent.agentId,
                            commands = listOf(
                                com.universal.messenger.viewmodel.AgentCommandUi("status", "Show gateway and bridge status", "General", "normal"),
                                com.universal.messenger.viewmodel.AgentCommandUi("reset", "Reset the current session and clear its memory", "Session", "dangerous")
                            ),
                            commandsState = com.universal.messenger.viewmodel.LoadState.Loaded
                        ),
                        isDefault = true,
                        alias = "My Hermes",
                        refresh = com.universal.messenger.viewmodel.RefreshUiState(),
                        canRemove = true,
                        onIntent = {},
                        onOpenChat = {},
                        nowMillis = 1_793_000_000_000L
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun agentDetailsLight() {
        showAgentDetails(dark = false)
        rule.onNodeWithTag("capability-approvals").performClick()
        rule.saveScreenshot("agent-details-light")
    }

    @Test fun agentDetailsDark() {
        showAgentDetails(dark = true)
        rule.onNodeWithTag("agent-details").performScrollToNode(hasText("Remove agent"))
        rule.saveScreenshot("agent-details-dark")
    }

    private fun showSystemStatus(dark: Boolean, systemStatus: com.universal.messenger.viewmodel.SystemStatusUiState) {
        showApp(
            dark = dark,
            initial = ScreenshotSupport.seededState().copy(
                gatewayBaseUrl = "https://gateway.example",
                systemStatus = systemStatus
            )
        )
        openTab("Settings")
        rule.onNodeWithTag("settings-list").performScrollToNode(hasText("System status"))
        rule.onNode(hasText("System status") and hasClickAction()).performClick()
        rule.waitForIdle()
    }

    @Test fun systemStatusOkLight() {
        showSystemStatus(
            dark = false,
            com.universal.messenger.viewmodel.SystemStatusUiState(
                status = com.universal.messenger.ui.settings.SystemStatusFixtures.ok(),
                fetchedAt = 1L
            )
        )
        rule.saveScreenshot("system-status-ok-light")
    }

    @Test fun systemStatusDegradedDark() {
        showSystemStatus(
            dark = true,
            com.universal.messenger.viewmodel.SystemStatusUiState(
                status = com.universal.messenger.ui.settings.SystemStatusFixtures.degraded(),
                fetchedAt = 1L
            )
        )
        rule.onNodeWithTag("system-status-list").performScrollToNode(hasText("Health check timed out"))
        rule.saveScreenshot("system-status-degraded-dark")
    }

    @Test fun systemStatusNotSupportedLight() {
        showSystemStatus(
            dark = false,
            com.universal.messenger.viewmodel.SystemStatusUiState(
                failure = com.universal.messenger.network.SystemStatusFailure.NotSupported,
                failureSerial = 1
            )
        )
        rule.saveScreenshot("system-status-not-supported-light")
    }
}
