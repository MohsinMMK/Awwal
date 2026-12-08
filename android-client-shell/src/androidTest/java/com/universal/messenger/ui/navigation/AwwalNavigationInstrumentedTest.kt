package com.universal.messenger.ui.navigation

import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.testing.TestNavHostController
import androidx.navigation.toRoute
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.InboxFilter
import com.universal.messenger.ui.shell.AwwalAppSection
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.AwwalSetupState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AwwalNavigationInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var navController: TestNavHostController
    private val handledIntents = mutableListOf<ChatIntent>()
    private var uiState by mutableStateOf(ChatUiState())

    @Before
    fun setUp() {
        handledIntents.clear()
        uiState = ChatUiState()
        composeRule.setContent {
            val context = LocalContext.current
            navController = remember {
                TestNavHostController(context).apply {
                    navigatorProvider.addNavigator(ComposeNavigator())
                }
            }
            UniversalMessengerTheme {
                AwwalNavHost(
                    uiState = uiState,
                    accountSetupState = AwwalSetupState(),
                    googleSignInConfigured = false,
                    onAccountSetupIntent = {},
                    onGoogleSignIn = {},
                    onCopyInstallationCommand = {},
                    onIntent = { intent ->
                        handledIntents += intent
                        when (intent) {
                            is ChatIntent.OpenChat -> {
                                uiState = uiState.copy(
                                    activeAgentId = intent.agentId,
                                    activeSessionId = intent.sessionId ?: "default"
                                )
                            }
                            ChatIntent.ClearPendingShare -> {
                                uiState = uiState.copy(
                                    pendingShareText = null,
                                    pendingShareAttachment = null
                                )
                            }
                            is ChatIntent.SetInboxSearchQuery -> {
                                uiState = uiState.copy(inboxSearchQuery = intent.query)
                            }
                            is ChatIntent.SetInboxFilter -> {
                                uiState = uiState.copy(inboxFilter = intent.filter)
                            }
                            is ChatIntent.UpdateComposerDraft -> {
                                val key = "${intent.agentId}:${intent.sessionId}"
                                uiState = uiState.copy(
                                    composerDrafts = if (intent.text.isEmpty()) {
                                        uiState.composerDrafts - key
                                    } else {
                                        uiState.composerDrafts + (key to intent.text)
                                    }
                                )
                            }
                            else -> Unit
                        }
                    },
                    onUnlockVault = {},
                    navController = navController
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun startDestinationIsHomeWithDockVisible() {
        assertCurrentDestination<HomeDestination>()
        composeRule.onNodeWithText("Your conversations start here").assertIsDisplayed()
        composeRule.onNodeWithText("All").assertIsDisplayed()
        composeRule.onNodeWithText("Pinned").assertIsDisplayed()
        composeRule.onNodeWithText("Archived").assertIsDisplayed()
        composeRule.onNode(navigationItem("Home")).assertIsDisplayed()
        composeRule.onNode(navigationItem("Agents")).assertIsDisplayed()
        composeRule.onNode(navigationItem("Settings")).assertIsDisplayed()
    }

    @Test
    fun homeSearchTakesOverToolbarAndClosesCleanly() {
        composeRule.onNodeWithContentDescription("Search chats").performClick()
        composeRule.onNodeWithContentDescription("Close search").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextInput("hermes")
        composeRule.waitForIdle()

        assertTrue(handledIntents.contains(ChatIntent.SetInboxSearchQuery("hermes")))
        composeRule.onNodeWithContentDescription("Clear search").assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription("Close search").performClick()

        composeRule.onNode(hasText("Awwal") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Search chats").assertIsDisplayed()
        assertTrue(handledIntents.contains(ChatIntent.SetInboxSearchQuery("")))
    }

    @Test
    fun homeConversationFiltersAreVisibleAndDispatchSelection() {
        composeRule.onNodeWithText("All").assertIsDisplayed()
        composeRule.onNodeWithText("Pinned").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertTrue(handledIntents.contains(ChatIntent.SetInboxFilter(InboxFilter.Pinned)))
        composeRule.onNodeWithText("Archived").assertIsDisplayed()
    }

    @Test
    fun agentsEmptyStateShowsRuntimeTruth() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(AwwalAppSection.Agents)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("No agents connected").assertIsDisplayed()
        composeRule.onNodeWithText("Gateway status unknown").assertIsDisplayed()
    }

    @Test
    fun settingsKeepsAdvancedDetailBehindFocusedRows() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(AwwalAppSection.Settings)
        }
        composeRule.waitForIdle()

        // The nav item is also labelled "Settings"; the screen title is the heading.
        composeRule.onNode(hasText("Settings") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithText("Awwal gateway").assertIsDisplayed()
        composeRule.onNodeWithText("Notifications").assertIsDisplayed()
        composeRule.onNodeWithText("Advanced").assertIsDisplayed()
        composeRule.onNodeWithText("Production readiness").assertIsNotDisplayed()
        composeRule.onNodeWithText("Gateway server").assertIsNotDisplayed()
        assertTrue(handledIntents.none { it == ChatIntent.RefreshAuditEvents })

        // Advanced sits at the bottom of the list; scroll it clear of the FAB area like a user would.
        composeRule.onNodeWithTag("settings-list").performScrollToNode(hasText("Gateway activity"))
        composeRule.onNodeWithText("Gateway activity").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            handledIntents.contains(ChatIntent.RefreshAuditEvents)
        }
        composeRule.onNodeWithText("Recent events are redacted by the gateway.")
            .assertIsDisplayed()
    }

    @Test
    fun toolbarBackFromChatReturnsToOpeningSection() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(AwwalAppSection.Agents)
            navController.navigateToChat("hermes", "session-a")
        }
        composeRule.waitForIdle()

        assertCurrentDestination<ChatDestination>()
        composeRule.onNode(navigationItem("Home")).assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription("Back").assertIsDisplayed().performClick()

        assertCurrentDestination<AgentsDestination>()
        composeRule.onNode(navigationItem("Agents")).assertIsDisplayed()
    }

    @Test
    fun systemBackStackFromChatReturnsToOpeningSection() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(AwwalAppSection.Agents)
            navController.navigateToChat("hermes", "session-a")
        }
        composeRule.waitForIdle()

        pressBack()
        composeRule.waitForIdle()

        assertCurrentDestination<AgentsDestination>()
        composeRule.onNode(navigationItem("Agents")).assertIsDisplayed()
    }

    @Test
    fun switchingChatReplacesCurrentChatAndPreservesOrigin() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(AwwalAppSection.Agents)
            navController.navigateToChat("hermes", "session-a")
            navController.navigateToChat("hermes", "session-b")
        }
        composeRule.waitForIdle()

        val route = composeRule.runOnIdle {
            navController.currentBackStackEntry!!.toRoute<ChatDestination>()
        }
        assertEquals(ChatDestination("hermes", "session-b"), route)

        composeRule.runOnIdle {
            assertTrue(navController.popBackStack())
        }
        assertCurrentDestination<AgentsDestination>()
    }

    @Test
    fun repeatedTopLevelSelectionDoesNotDuplicateDestination() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(AwwalAppSection.Agents)
            navController.navigateToTopLevel(AwwalAppSection.Agents)
            assertTrue(navController.popBackStack())
        }

        assertCurrentDestination<HomeDestination>()
    }

    @Test
    fun vaultBackReturnsToSettings() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(AwwalAppSection.Settings)
            navController.navigate(VaultDestination)
            assertTrue(navController.popBackStack())
        }

        assertCurrentDestination<SettingsDestination>()
    }

    @Test
    fun incomingShareNavigatesBeforeTargetChatConsumesPayload() {
        composeRule.runOnIdle {
            navController.navigateToChat("other-agent", "session-a")
            uiState = uiState.copy(pendingShareText = "shared text")
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            handledIntents.any { it == ChatIntent.ClearPendingShare }
        }

        val route = composeRule.runOnIdle {
            navController.currentBackStackEntry!!.toRoute<ChatDestination>()
        }
        assertEquals("hermes", route.agentId)
        val openTargetIndex = handledIntents.indexOfFirst {
            it is ChatIntent.OpenChat && it.agentId == "hermes"
        }
        val clearIndex = handledIntents.indexOfFirst { it == ChatIntent.ClearPendingShare }
        assertTrue(openTargetIndex >= 0)
        assertTrue(clearIndex > openTargetIndex)
        composeRule.onNodeWithText("shared text").assertIsDisplayed()
    }

    private inline fun <reified T : Any> assertCurrentDestination() {
        composeRule.runOnIdle {
            assertTrue(navController.currentBackStackEntry?.destination?.hasRoute<T>() == true)
        }
    }

    /** Navigation suite items merge their label text and expose selectable (tab) semantics. */
    private fun navigationItem(label: String): SemanticsMatcher = hasText(label) and isSelectable()
}
