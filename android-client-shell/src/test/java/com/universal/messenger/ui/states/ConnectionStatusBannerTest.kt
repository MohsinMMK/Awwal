package com.universal.messenger.ui.states

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.ConnectionBannerUi
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ConnectionStatusBannerTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun bannerIsPoliteRetryDispatchesAndHiddenRendersNothing() {
        var state by mutableStateOf<ConnectionBannerUi>(ConnectionBannerUi.GatewayUnreachable("gw.example"))
        var retries = 0
        var reconnects = 0
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                ConnectionStatusBanner(state = state, onRetry = { retries++ }, onReconnect = { reconnects++ })
            }
        }
        fun banner() = rule.onNodeWithTag(ConnectionBannerTestTags.Banner).fetchSemanticsNode()
        assertEquals(LiveRegionMode.Polite, banner().config.getOrNull(SemanticsProperties.LiveRegion))
        rule.onNode(hasText("Your phone is online, but gw.example isn't responding.", substring = true), useUnmergedTree = true)
            .assertDoesNotExist() // read once, through the live region's description
        assertNull(
            "the description is applied after the node is on screen",
            banner().config.getOrNull(SemanticsProperties.ContentDescription)
        )
        val nodeId = banner().id
        rule.mainClock.advanceTimeBy(LIVE_REGION_ARM_DELAY_MILLIS + 100)
        rule.waitForIdle()
        assertEquals(
            listOf("Can't reach your gateway. Your phone is online, but gw.example isn't responding."),
            banner().config.getOrNull(SemanticsProperties.ContentDescription)
        )
        assertEquals(nodeId, banner().id)

        rule.onNode(hasText("Retry") and hasClickAction()).performClick()
        assertEquals(1, retries)

        state = ConnectionBannerUi.NeedsReconnect
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(LIVE_REGION_ARM_DELAY_MILLIS + 100)
        rule.waitForIdle()
        assertEquals("a state change is a property change on the same live node", nodeId, banner().id)
        assertEquals(
            listOf(
                "This phone needs to reconnect. " +
                    "Sign in again or use local recovery to restore access to your gateway."
            ),
            banner().config.getOrNull(SemanticsProperties.ContentDescription)
        )
        rule.onNode(hasText("Reconnect") and hasClickAction()).performClick()
        assertEquals(1, reconnects)

        state = ConnectionBannerUi.Hidden
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        assertTrue(
            rule.onAllNodes(hasText("", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun hiddenFromTheStartRendersNoText() {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                ConnectionStatusBanner(ConnectionBannerUi.Hidden, onRetry = {}, onReconnect = {})
            }
        }
        assertTrue(
            rule.onAllNodes(hasText("", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        )
    }
}
