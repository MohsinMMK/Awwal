package com.universal.messenger.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.testing.TestNavHostController
import androidx.navigation.toRoute
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.ui.shell.HermesAppSection
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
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
        composeRule.onNodeWithContentDescription("Home").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Agents").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Settings").assertIsDisplayed()
    }

    @Test
    fun toolbarBackFromChatReturnsToOpeningSection() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(HermesAppSection.Agents)
            navController.navigateToChat("hermes", "session-a")
        }
        composeRule.waitForIdle()

        assertCurrentDestination<ChatDestination>()
        composeRule.onNodeWithContentDescription("Home").assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription("Back").assertIsDisplayed().performClick()

        assertCurrentDestination<AgentsDestination>()
        composeRule.onNodeWithContentDescription("Agents").assertIsDisplayed()
    }

    @Test
    fun systemBackStackFromChatReturnsToOpeningSection() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(HermesAppSection.Agents)
            navController.navigateToChat("hermes", "session-a")
        }
        composeRule.waitForIdle()

        pressBack()
        composeRule.waitForIdle()

        assertCurrentDestination<AgentsDestination>()
        composeRule.onNodeWithContentDescription("Agents").assertIsDisplayed()
    }

    @Test
    fun switchingChatReplacesCurrentChatAndPreservesOrigin() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(HermesAppSection.Agents)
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
            navController.navigateToTopLevel(HermesAppSection.Agents)
            navController.navigateToTopLevel(HermesAppSection.Agents)
            assertTrue(navController.popBackStack())
        }

        assertCurrentDestination<HomeDestination>()
    }

    @Test
    fun vaultBackReturnsToSettings() {
        composeRule.runOnIdle {
            navController.navigateToTopLevel(HermesAppSection.Settings)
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
}
