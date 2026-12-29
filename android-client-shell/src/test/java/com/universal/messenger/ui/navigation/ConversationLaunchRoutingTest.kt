package com.universal.messenger.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.testing.TestNavHostController
import androidx.navigation.toRoute
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.conversations.ConversationKey
import com.universal.messenger.conversations.ConversationLaunchRequest
import com.universal.messenger.conversations.ConversationLaunchValidation
import com.universal.messenger.conversations.LaunchSource
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.AwwalSetupState
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * T4 0.2: launches route through `navigateToChat` (no nested Chat), cross-gateway or deleted
 * conversations stay on Home with an inline message, and New chat starts a session.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xxhdpi")
class ConversationLaunchRoutingTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var navController: TestNavHostController
    private val intents = mutableListOf<ChatIntent>()
    private var uiState by mutableStateOf(
        ChatUiState(
            initialContentLoaded = true,
            availableAgents = listOf(
                AgentEntity(TEST_GATEWAY_CONFIG_ID, "hermes", "Hermes", "", "Agent", "https://gw/hermes")
            )
        )
    )
    private var pending by mutableStateOf<ConversationLaunchRequest?>(null)
    private var validation = ConversationLaunchValidation.VALID
    private val visible = mutableListOf<Pair<String?, String?>>()

    private fun show() {
        rule.setContent {
            val context = LocalContext.current
            navController = remember {
                TestNavHostController(context).apply { navigatorProvider.addNavigator(ComposeNavigator()) }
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
                        intents += intent
                        if (intent is ChatIntent.OpenChat) {
                            uiState = uiState.copy(
                                activeAgentId = intent.agentId,
                                activeSessionId = intent.sessionId ?: "default"
                            )
                        }
                    },
                    onUnlockVault = {},
                    navController = navController,
                    pendingLaunch = pending,
                    onLaunchConsumed = { pending = null },
                    onVisibleConversationChanged = { agentId, sessionId -> visible += agentId to sessionId },
                    launchValidator = { validation }
                )
            }
        }
        rule.waitForIdle()
    }

    private fun open(sessionId: String) = ConversationLaunchRequest.OpenConversation(
        ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", sessionId),
        LaunchSource.NOTIFICATION
    )

    private fun backStackRoutes(): List<String> = navController.currentBackStack.value
        .mapNotNull { entry ->
            when {
                entry.destination.hasRoute<HomeDestination>() -> "home"
                entry.destination.hasRoute<ChatDestination>() -> "chat:" + entry.toRoute<ChatDestination>().sessionId
                else -> null
            }
        }

    @Test
    fun launchOnHomeBuildsHomeThenChat() {
        show()
        pending = open("s1")
        rule.waitForIdle()
        assertEquals(listOf("home", "chat:s1"), backStackRoutes())
        assertNull(pending)
        assertEquals("hermes" to "s1", visible.last())
    }

    @Test
    fun launchWhileInChatReplacesTheChatEntry() {
        show()
        pending = open("s1")
        rule.waitForIdle()
        val depth = navController.currentBackStack.value.size
        pending = open("s2")
        rule.waitForIdle()
        assertEquals(listOf("home", "chat:s2"), backStackRoutes())
        assertEquals(depth, navController.currentBackStack.value.size)
        assertEquals("hermes" to "s2", visible.last())
    }

    @Test
    fun crossGatewayLaunchStaysHomeWithInlineMessage() {
        validation = ConversationLaunchValidation.DIFFERENT_GATEWAY
        show()
        pending = open("s1")
        rule.waitForIdle()
        assertEquals(listOf("home"), backStackRoutes())
        assertTrue(
            ChatIntent.ShowInlineMessage("This conversation belongs to a different gateway connection.") in intents
        )
        assertNull(pending)
    }

    @Test
    fun missingConversationReturnsHomeFromChat() {
        show()
        pending = open("s1")
        rule.waitForIdle()
        validation = ConversationLaunchValidation.UNAVAILABLE
        pending = open("gone")
        rule.waitForIdle()
        assertEquals(listOf("home"), backStackRoutes())
        assertTrue(ChatIntent.ShowInlineMessage("This conversation is no longer available.") in intents)
        assertEquals(null to null, visible.last())
    }

    @Test
    fun newChatOpensChatAndStartsASession() {
        show()
        pending = ConversationLaunchRequest.NewChat(LaunchSource.SHORTCUT)
        rule.waitForIdle()
        val routes = backStackRoutes()
        assertEquals("home", routes.first())
        assertEquals(2, routes.size)
        assertTrue(routes.last().startsWith("chat:"))
        assertTrue(ChatIntent.StartNewSession("hermes") in intents)
    }

    @Test
    fun newChatWithoutAgentsShowsOnboarding() {
        uiState = uiState.copy(availableAgents = emptyList())
        show()
        pending = ConversationLaunchRequest.NewChat(LaunchSource.WIDGET)
        rule.waitForIdle()
        assertEquals(listOf("home"), backStackRoutes())
        assertTrue(ChatIntent.ShowOnboarding in intents)
    }

    @Test
    fun directShareTargetOpensThatConversationAndSatisfiesTheConsumptionGate() {
        show()
        uiState = uiState.copy(
            pendingShareText = "Shared note",
            pendingShareTarget = com.universal.messenger.viewmodel.ShareTarget("hermes", "s7")
        )
        rule.waitForIdle()
        assertEquals(listOf("home", "chat:s7"), backStackRoutes())
        // A share without a target keeps the existing new-Hermes-chat route.
        uiState = uiState.copy(pendingShareText = "Another", pendingShareTarget = null)
        rule.waitForIdle()
        assertEquals("home", backStackRoutes().first())
        assertEquals(2, backStackRoutes().size)
    }

    @Test
    fun launchWaitsForInitialContent() {
        uiState = uiState.copy(initialContentLoaded = false)
        show()
        pending = open("s1")
        rule.waitForIdle()
        assertEquals(listOf("home"), backStackRoutes())
        uiState = uiState.copy(initialContentLoaded = true)
        rule.waitForIdle()
        assertEquals(listOf("home", "chat:s1"), backStackRoutes())
    }
}
