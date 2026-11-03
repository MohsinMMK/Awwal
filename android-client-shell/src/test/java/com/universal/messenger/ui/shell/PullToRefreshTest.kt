package com.universal.messenger.ui.shell

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.InboxFilter
import com.universal.messenger.screenshots.ScreenshotSupport
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.RefreshUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** T5-F2: pull to refresh and the visible Refresh buttons on Home and Agents. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xxhdpi")
class PullToRefreshTest {
    @get:Rule
    val rule = createComposeRule()

    private fun showHome(
        isRefreshing: Boolean = false,
        summariesEmpty: Boolean = false,
        onRefresh: () -> Unit
    ) {
        val state = ScreenshotSupport.seededState()
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                HomeInboxScreen(
                    summaries = if (summariesEmpty) emptyList() else state.inboxSummaries,
                    inboxSearchQuery = "",
                    inboxFilter = InboxFilter.All,
                    onIntent = {},
                    onOpenChat = { _, _ -> },
                    hasConnectedAgents = true,
                    bottomPadding = 16.dp,
                    includeStatusBarsPadding = false,
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh
                )
            }
        }
        rule.waitForIdle()
    }

    private fun showAgents(state: ChatUiState, intents: MutableList<ChatIntent>) {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                AgentsScreen(
                    uiState = state,
                    onIntent = { intents += it },
                    onOpenChat = {},
                    bottomPadding = 16.dp,
                    includeStatusBarsPadding = false
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun pullingHomeListRequestsRefresh() {
        var refreshes = 0
        showHome { refreshes++ }
        rule.onNodeWithTag("home-pull-refresh").performTouchInput {
            swipeDown(startY = top + 10f, endY = bottom, durationMillis = 600)
        }
        rule.waitForIdle()
        assertEquals(1, refreshes)
    }

    @Test
    fun pullingEmptyHomeCanvasRequestsRefresh() {
        var refreshes = 0
        showHome(summariesEmpty = true) { refreshes++ }
        rule.onNodeWithTag("home-pull-refresh").performTouchInput {
            swipeDown(startY = top + 10f, endY = bottom, durationMillis = 600)
        }
        rule.waitForIdle()
        assertEquals(1, refreshes)
    }

    @Test
    fun homeRefreshButtonRefreshesAndIsDisabledWhileRefreshing() {
        var refreshes = 0
        showHome { refreshes++ }
        rule.onNodeWithContentDescription("Refresh chats").assertIsEnabled().performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun homeRefreshButtonDisabledWhileRefreshing() {
        showHome(isRefreshing = true) {}
        rule.onNodeWithContentDescription("Refresh chats").assertIsNotEnabled()
    }

    @Test
    fun pullingAgentsRequestsRefreshAgents() {
        val intents = mutableListOf<ChatIntent>()
        showAgents(ScreenshotSupport.seededState(), intents)
        rule.onNodeWithTag("agents-pull-refresh").performTouchInput {
            swipeDown(startY = top + 10f, endY = bottom, durationMillis = 600)
        }
        rule.waitForIdle()
        assertEquals(listOf<ChatIntent>(ChatIntent.RefreshAgents), intents)
    }

    @Test
    fun agentsErrorShowsRetryAndButtonDisabledWhileRefreshing() {
        val intents = mutableListOf<ChatIntent>()
        showAgents(
            ScreenshotSupport.seededState().copy(
                agentsRefresh = RefreshUiState(refreshing = true, error = "No connection to the Gateway", errorSerial = 1)
            ),
            intents
        )
        rule.onNodeWithContentDescription("Refresh agents").assertIsNotEnabled()
        rule.onNodeWithText("No connection to the Gateway").assertExists()
        rule.onNodeWithText("Retry").performClick()
        assertTrue(intents.contains(ChatIntent.RefreshAgents))
    }
}
