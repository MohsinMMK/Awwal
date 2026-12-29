package com.universal.messenger.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.network.SystemStatusFailure
import com.universal.messenger.screenshots.ScreenshotSupport
import com.universal.messenger.ui.navigation.AwwalNavHost
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.AwwalSetupState
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.SystemStatusUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T5-F5: system status screen states and navigation from Settings. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class SystemStatusScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private var refreshes = 0
    private var reconnects = 0

    private fun show(state: SystemStatusUiState, configured: Boolean = true) {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                SystemStatusScreen(
                    state = state,
                    gatewayConfigured = configured,
                    onRefresh = { refreshes++ },
                    onNavigateBack = {},
                    onReconnect = { reconnects++ },
                    onOpenSetup = {},
                    bottomPadding = 16.dp,
                    includeStatusBarsPadding = false
                )
            }
        }
        rule.waitForIdle()
    }

    private fun scrollTo(text: String) =
        rule.onNodeWithTag("system-status-list").performScrollToNode(hasText(text, substring = true))

    @Test
    fun okFixtureRendersContract() {
        show(SystemStatusUiState(status = SystemStatusFixtures.ok(), fetchedAt = 1L))
        rule.onNodeWithText("All systems operational").assertExists()
        scrollTo("Native RPC")
        assertTrue(rule.onAllNodesWithText("Hermes").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Native RPC", substring = true).assertExists()
        scrollTo("OpenAI-compatible")
        rule.onNodeWithText("Disabled").assertExists()
        scrollTo("secret-redaction")
        rule.onNodeWithText("secret-redaction", substring = true).assertExists()
        rule.onNodeWithText("Redacted messages: 1", substring = true).assertExists()
        scrollTo("Active phones")
        rule.onNodeWithText("Active phones 2").assertExists()
    }

    @Test
    fun degradedShowsStatusAndBridgeError() {
        show(SystemStatusUiState(status = SystemStatusFixtures.degraded(), fetchedAt = 1L))
        rule.onNodeWithText("Degraded").assertExists()
        scrollTo("Health check timed out")
        rule.onNodeWithText("Health check timed out").assertExists()
    }

    @Test
    fun notSupportedAsksToUpdateTheGateway() {
        show(SystemStatusUiState(failure = SystemStatusFailure.NotSupported, failureSerial = 1))
        rule.onNodeWithText("This Gateway doesn't report system status yet").assertExists()
        rule.onNodeWithText("Update the Gateway", substring = true).assertExists()
    }

    @Test
    fun unauthenticatedOffersReconnect() {
        show(SystemStatusUiState(failure = SystemStatusFailure.Unauthenticated, failureSerial = 1))
        rule.onNodeWithText("Reconnect").performClick()
        assertEquals(1, reconnects)
    }

    @Test
    fun refreshActionCallsOnRefresh() {
        show(SystemStatusUiState(status = SystemStatusFixtures.ok(), fetchedAt = 1L))
        val initial = refreshes
        assertEquals(1, initial) // loads on open
        rule.onNodeWithContentDescription("Refresh system status").performClick()
        assertEquals(initial + 1, refreshes)
    }

    @Test
    fun notConfiguredOffersSetup() {
        show(SystemStatusUiState(), configured = false)
        rule.onNodeWithText("Connect a Gateway first").assertExists()
        rule.onNodeWithText("Open setup").assertExists()
    }

    @Test
    fun settingsRowNavigatesToSystemStatus() {
        val intents = mutableListOf<ChatIntent>()
        var state by mutableStateOf(ScreenshotSupport.seededState())
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                AwwalNavHost(
                    uiState = state,
                    accountSetupState = AwwalSetupState(),
                    googleSignInConfigured = false,
                    onAccountSetupIntent = {},
                    onGoogleSignIn = {},
                    onCopyInstallationCommand = {},
                    onIntent = { intents += it },
                    onUnlockVault = {}
                )
            }
        }
        rule.onNode(hasText("Settings") and isSelectable()).performClick()
        rule.onNodeWithTag("settings-list").performScrollToNode(hasText("System status"))
        rule.onNodeWithText("System status").performClick()
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("System status").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithContentDescription("Navigate up").assertExists()
        assertTrue(intents.contains(ChatIntent.RefreshSystemStatus))
    }

    private var liveState by mutableStateOf(SystemStatusUiState())
    private var liveVisible by mutableStateOf(true)
    private var liveGatewayKey by mutableStateOf("http://gw#1")

    private fun showLive(initial: SystemStatusUiState, nowMillis: () -> Long = System::currentTimeMillis) {
        liveState = initial
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                if (liveVisible) {
                    SystemStatusScreen(
                        state = liveState,
                        gatewayConfigured = true,
                        onRefresh = { refreshes++ },
                        onNavigateBack = {},
                        onReconnect = { reconnects++ },
                        onOpenSetup = {},
                        bottomPadding = 16.dp,
                        includeStatusBarsPadding = false,
                        gatewayKey = liveGatewayKey,
                        nowMillis = nowMillis
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private val staleUnavailable = "Couldn't refresh system status. Gateway is temporarily unavailable"

    @Test
    fun staleFailureSnackbarShowsOnceAndIsNotReplayedOnReopen() {
        showLive(SystemStatusUiState(status = SystemStatusFixtures.ok(), fetchedAt = 1L))
        liveState = liveState.copy(failure = SystemStatusFailure.Unavailable(503, null), failureSerial = 1)
        rule.waitForIdle()
        rule.onNodeWithText(staleUnavailable).assertExists()
        rule.onNodeWithText("Retry").assertExists()

        // Leave and reopen the screen: the ViewModel still holds failure #1.
        liveVisible = false
        rule.waitForIdle()
        liveVisible = true
        rule.waitForIdle()
        rule.onNodeWithText(staleUnavailable).assertDoesNotExist()

        liveState = liveState.copy(failureSerial = 2)
        rule.waitForIdle()
        rule.onNodeWithText(staleUnavailable).assertExists()
    }

    @Test
    fun staleRateLimitSnackbarOffersNoRetryDuringTheWait() {
        val now = 1_000_000L
        showLive(SystemStatusUiState(status = SystemStatusFixtures.ok(), fetchedAt = 1L), nowMillis = { now })
        liveState = liveState.copy(
            failure = SystemStatusFailure.RateLimited(60),
            failureSerial = 1,
            retryNotBefore = now + 60_000
        )
        rule.waitForIdle()
        rule.onNodeWithText("Couldn't refresh system status. Too many requests. Try again in 60 s.").assertExists()
        rule.onNodeWithText("Retry").assertDoesNotExist()
    }

    @Test
    fun credentialReinstallOnSameUrlReloads() {
        showLive(SystemStatusUiState(failure = SystemStatusFailure.Unauthenticated, failureSerial = 1))
        assertEquals(1, refreshes) // loads on open
        // Reconnect re-pairs the same URL: the ViewModel resets the state and bumps the revision.
        liveState = SystemStatusUiState(gatewayRevision = 2)
        liveGatewayKey = "http://gw#2"
        rule.waitForIdle()
        assertEquals(2, refreshes)
    }
}
