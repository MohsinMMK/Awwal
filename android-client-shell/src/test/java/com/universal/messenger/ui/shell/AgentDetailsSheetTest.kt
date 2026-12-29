package com.universal.messenger.ui.shell

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.AgentCommandUi
import com.universal.messenger.viewmodel.AgentDetailsUiState
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.LoadState
import com.universal.messenger.viewmodel.RefreshUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T5-F3: agent details content (rendered without the sheet window). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AgentDetailsSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val intents = mutableListOf<ChatIntent>()

    private fun agent(id: String = "hermes", name: String = "Hermes") = AgentEntity(
        gatewayConfigId = "gw", agentId = id, name = name, avatarUrl = "", description = "Connected agent",
        endpoint = "https://gateway/agents/$id", capabilities = "chat,approvals,vision"
    )

    private fun show(
        agent: AgentEntity = agent(),
        details: AgentDetailsUiState? = AgentDetailsUiState(
            agentId = agent.agentId,
            commands = listOf(AgentCommandUi("status", "Show status", "General", "normal")),
            commandsState = LoadState.Loaded
        ),
        alias: String? = null,
        canRemove: Boolean = true,
        isDefault: Boolean = false
    ) {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                AgentDetailsContent(
                    agent = agent,
                    details = details,
                    isDefault = isDefault,
                    alias = alias,
                    refresh = RefreshUiState(),
                    canRemove = canRemove,
                    onIntent = { intents += it },
                    onOpenChat = {}
                )
            }
        }
        rule.waitForIdle()
    }

    private fun scrollTo(text: String) =
        rule.onNodeWithTag("agent-details").performScrollToNode(hasText(text, substring = true))

    @Test
    fun toggleDefaultSendsIntent() {
        show(agent = agent("openclaw", "OpenClaw"))
        rule.onNodeWithTag("agent-default-toggle").performClick()
        assertEquals(listOf<ChatIntent>(ChatIntent.SetDefaultAgent("openclaw")), intents)
    }

    @Test
    fun displayNameRowOpensRenameDialog() {
        show(alias = "My Hermes")
        rule.onNodeWithTag("agent-display-name").performClick()
        rule.onNodeWithTag("agent-alias-field").assertExists()
        rule.onNodeWithText("Reset").performClick()
        assertEquals(listOf<ChatIntent>(ChatIntent.SetAgentAlias("hermes", null)), intents)
    }

    /**
     * Note: this class runs in Robolectric's default (legacy) graphics mode with default qualifiers. Under
     * `GraphicsMode.NATIVE` or the screenshot display qualifiers, an `OutlinedTextField` inside an `AlertDialog` window never reaches
     * Compose idle (harness limitation; the screenshot classes do not type into dialogs).
     */
    @Test
    fun renameDialogSavesRawTextAndCapsAt40() {
        val saved = mutableListOf<String>()
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                AgentAliasDialog(currentAlias = null, onSave = { saved += it }, onReset = {}, onDismiss = {})
            }
        }
        rule.onNodeWithTag("agent-alias-field").performTextReplacement("  My  Hermes ")
        rule.onNodeWithText("13/40").assertExists()
        rule.onNodeWithText("Only on this phone").assertExists()
        rule.onNodeWithText("Reset").assertDoesNotExist()
        rule.onNodeWithText("Save").performClick()
        assertEquals(listOf("  My  Hermes "), saved)

        rule.onNodeWithTag("agent-alias-field").performTextReplacement("x".repeat(41))
        rule.onNodeWithText("41/40").assertExists()
        rule.onNodeWithText("Use 40 characters or fewer").assertExists()
        rule.onNodeWithText("Save").assertIsNotEnabled()
    }

    @Test
    fun removeHiddenForDeviceCredential() {
        show(canRemove = false)
        scrollTo("Agents are managed on the Gateway")
        rule.onNodeWithText("Remove agent").assertDoesNotExist()
    }

    @Test
    fun removeConfirmsThenSendsIntent() {
        show()
        scrollTo("Remove agent")
        rule.onNodeWithText("Remove agent").performClick()
        rule.onNodeWithText("Remove Hermes?").assertExists()
        rule.onNodeWithText("Remove").performClick()
        assertEquals(listOf<ChatIntent>(ChatIntent.RemoveAgent("hermes")), intents)
    }

    @Test
    fun capabilityChipShowsExplanation() {
        show()
        scrollTo("Approvals")
        rule.onNodeWithText("Asks before running sensitive actions").assertDoesNotExist()
        rule.onNodeWithTag("capability-approvals").performClick()
        rule.onNodeWithText("Asks before running sensitive actions").assertExists()
        assertTrue(intents.isEmpty())
    }

    @Test
    fun commandsUnsupportedStateShowsMessage() {
        show(details = AgentDetailsUiState("hermes", commandsState = LoadState.Unsupported))
        scrollTo("doesn't expose a command catalog")
        rule.onNodeWithText("This agent doesn't expose a command catalog").assertExists()
    }

    @Test
    fun aliasShowsGatewayName() {
        show(alias = "My Hermes")
        assertTrue(rule.onAllNodesWithText("My Hermes").fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithText("Gateway name: Hermes").assertExists()
    }
}
