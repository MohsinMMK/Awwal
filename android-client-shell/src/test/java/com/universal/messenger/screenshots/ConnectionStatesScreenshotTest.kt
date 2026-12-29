package com.universal.messenger.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.universal.messenger.model.ConnectionBannerUi
import com.universal.messenger.model.LiveStreamConnectionUi
import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.RunPhaseUi
import com.universal.messenger.ui.RunActivityRow
import com.universal.messenger.ui.navigation.AwwalNavHost
import com.universal.messenger.ui.states.ConnectionBannerTestTags
import com.universal.messenger.ui.states.ConnectionStatusBanner
import com.universal.messenger.ui.chat.ChatMessageAuthor
import com.universal.messenger.ui.chat.ChatMessageUi
import com.universal.messenger.ui.chat.ChatShell
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import com.universal.messenger.viewmodel.AwwalSetupState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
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

    private fun show(dark: Boolean, fontScale: Float? = null, content: @Composable () -> Unit) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale ?: density.fontScale)
            ) {
                UniversalMessengerTheme(darkTheme = dark) {
                    Surface(color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxWidth().padding(16.dp)) { content() }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    @Composable
    private fun Banner(state: ConnectionBannerUi) {
        ConnectionStatusBanner(state = state, onRetry = {}, onReconnect = {})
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

    @Test fun bannerOfflineLight() {
        show(dark = false) { Banner(ConnectionBannerUi.Offline) }
        rule.saveScreenshot("banner-offline-light")
    }

    @Test fun bannerCaptiveDark() {
        show(dark = true) { Banner(ConnectionBannerUi.NoInternet(captivePortal = true)) }
        rule.saveScreenshot("banner-captive-dark")
    }

    @Test fun bannerGatewayUnreachableLight() {
        show(dark = false) { Banner(ConnectionBannerUi.GatewayUnreachable("gateway.example.com")) }
        rule.saveScreenshot("banner-gateway-unreachable-light")
    }

    @Test fun bannerGatewayUnreachableDarkFontScale2() {
        show(dark = true, fontScale = 2f) { Banner(ConnectionBannerUi.GatewayUnreachable("gateway.example.com")) }
        rule.saveScreenshot("banner-gateway-unreachable-dark-fontscale2")
    }

    @Test fun bannerNeedsReconnectLight() {
        show(dark = false) { Banner(ConnectionBannerUi.NeedsReconnect) }
        rule.saveScreenshot("banner-needs-reconnect-light")
    }

    @Test fun homeOfflineLight() {
        val state = ScreenshotSupport.seededState().copy(connectionBanner = ConnectionBannerUi.Offline)
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                AwwalNavHost(
                    uiState = state,
                    accountSetupState = AwwalSetupState(),
                    googleSignInConfigured = false,
                    onAccountSetupIntent = {},
                    onGoogleSignIn = {},
                    onCopyInstallationCommand = {},
                    onIntent = {},
                    onUnlockVault = {}
                )
            }
        }
        rule.waitForIdle()
        rule.saveScreenshot("home-offline-light")
    }

    private val runningActivity = RunActivityUiState(
        stableId = "run-1",
        messageId = 1,
        phase = RunPhaseUi.RUNNING,
        headline = "Hermes is responding",
        startedAt = System.currentTimeMillis() - 42_000L,
        updatedAt = System.currentTimeMillis()
    )

    @Test fun runRowReconnectingLight() {
        show(dark = false) {
            RunActivityRow(
                activity = runningActivity,
                hasVisibleReply = true,
                isPolling = false,
                liveConnection = LiveStreamConnectionUi.Reconnecting(attempt = 2, maxAttempts = 6)
            )
        }
        rule.saveScreenshot("run-row-reconnecting-light")
    }

    @Test fun runRowReconnectingLightFontScale2() {
        show(dark = false, fontScale = 2f) {
            RunActivityRow(
                activity = runningActivity,
                hasVisibleReply = true,
                isPolling = false,
                liveConnection = LiveStreamConnectionUi.Reconnecting(attempt = 2, maxAttempts = 6)
            )
        }
        rule.saveScreenshot("run-row-reconnecting-light-fontscale2")
    }

    /** The chat banner is pinned above the timeline, so it shows in a conversation taller than the screen. */
    @Test fun chatOfflineLongConversationLight() {
        val messages = (1..30).map { index ->
            ChatMessageUi(
                id = "m$index",
                author = if (index % 2 == 0) ChatMessageAuthor.Assistant else ChatMessageAuthor.User,
                text = if (index % 2 == 0) "Reply number $index from Hermes." else "Question number $index",
                timestamp = "09:${(10 + index).toString().padStart(2, '0')}",
                authorLabel = if (index % 2 == 0) "Hermes" else null
            )
        }
        lateinit var listState: LazyListState
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                listState = rememberLazyListState()
                ChatShell(
                    activeAgentName = "Hermes",
                    messages = messages,
                    listState = listState,
                    connectionBanner = ConnectionBannerUi.Offline
                )
            }
        }
        rule.runOnIdle { runBlocking { listState.scrollToItem(listState.layoutInfo.totalItemsCount - 1) } }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertTrue("the timeline is scrolled past its first item", listState.firstVisibleItemIndex > 0)
        rule.onNodeWithTag(ConnectionBannerTestTags.Banner).assertIsDisplayed()
        rule.saveScreenshot("chat-offline-long-light")
    }

    @Test fun runRowWaitingNetworkDark() {
        show(dark = true) {
            RunActivityRow(
                activity = runningActivity,
                hasVisibleReply = true,
                isPolling = false,
                liveConnection = LiveStreamConnectionUi.WaitingForNetwork
            )
        }
        rule.saveScreenshot("run-row-waiting-network-dark")
    }
}
