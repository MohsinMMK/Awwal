package com.universal.messenger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.InboxFilter
import com.universal.messenger.screenshots.ScreenshotSupport
import com.universal.messenger.ui.settings.SettingsScreen
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home, Agents and Settings share one pinned top app bar (AwwalTopAppBar) whose title
 * is a TalkBack heading, and their section titles are headings too.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xxhdpi")
class TopLevelHeaderTest {
    @get:Rule
    val rule = createComposeRule()

    private val state = ScreenshotSupport.seededState()

    private fun show(content: @Composable () -> Unit) {
        rule.setContent { UniversalMessengerTheme(darkTheme = false) { content() } }
        rule.waitForIdle()
    }

    private fun assertSingleHeading(text: String) {
        rule.onNode(hasText(text) and isHeading()).assertIsDisplayed()
    }

    @Test
    fun homeTitleAndChatsSectionAreHeadings() {
        show {
            HomeInboxScreen(
                summaries = state.inboxSummaries,
                inboxSearchQuery = "",
                inboxFilter = InboxFilter.All,
                onIntent = {},
                onOpenChat = { _, _ -> },
                hasConnectedAgents = true,
                bottomPadding = 16.dp,
                includeStatusBarsPadding = false
            )
        }
        assertSingleHeading("Awwal")
        assertSingleHeading("Chats")
    }

    @Test
    fun agentsTitleIsAHeadingInTheAppBar() {
        show {
            AgentsScreen(
                uiState = state,
                onIntent = {},
                onOpenChat = {},
                bottomPadding = 16.dp,
                includeStatusBarsPadding = false
            )
        }
        assertSingleHeading("Agents")
        // The title appears once: the bar replaced the old in-list page header.
        rule.onAllNodesWithText("Agents").fetchSemanticsNodes().let { nodes ->
            check(nodes.size == 1) { "Expected one \"Agents\" title, found ${nodes.size}" }
        }
    }

    @Test
    fun settingsTitleAndSectionsAreHeadings() {
        show {
            SettingsScreen(
                uiState = state,
                onIntent = {},
                onOpenVault = {},
                onOpenOnboarding = {},
                onExportDiagnostics = {},
                deliveryNotificationsEnabled = true,
                onRequestDeliveryNotifications = {},
                bottomPadding = 16.dp,
                includeStatusBarsPadding = false
            )
        }
        assertSingleHeading("Settings")
        assertSingleHeading("Connection")
    }
}
