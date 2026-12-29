package com.universal.messenger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.screenshots.ScreenshotSupport
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.AgentRemovalUiState
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T5-F3: the details sheet closes after a successful removal, independent of serial bookkeeping. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AgentsScreenRemovalTest {
    @get:Rule
    val rule = createComposeRule()

    private val intents = mutableListOf<ChatIntent>()
    private var state by mutableStateOf(ScreenshotSupport.seededState())

    private fun show(initial: ChatUiState) {
        state = initial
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

    private fun openSheetFor(name: String) {
        rule.onNodeWithText(name).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("agent-details").assertExists()
    }

    private fun completeRemovalOf(agentId: String, name: String, serial: Int) {
        state = state.copy(
            availableAgents = state.availableAgents.filterNot { it.agentId == agentId },
            agentRemoval = AgentRemovalUiState(agentId = agentId, agentName = name, completedSerial = serial)
        )
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    @Test
    fun successfulRemovalClosesSheetAndConfirms() {
        show(ScreenshotSupport.seededState())
        openSheetFor("OpenClaw")
        state = state.copy(agentRemoval = AgentRemovalUiState("openclaw", "OpenClaw", inProgress = true))
        rule.waitForIdle()
        completeRemovalOf("openclaw", "OpenClaw", serial = 1)

        rule.onNodeWithTag("agent-details").assertDoesNotExist()
        rule.onNodeWithText("OpenClaw removed").assertExists()
    }

    /**
     * Regression: a counter that is not newer than the one the screen started with (gateway
     * re-install, process death) used to leave the sheet open on the deleted agent.
     */
    @Test
    fun removalClosesSheetEvenWhenSerialIsNotNewer() {
        show(
            ScreenshotSupport.seededState().copy(
                agentRemoval = AgentRemovalUiState("ghost", "Ghost", completedSerial = 1)
            )
        )
        openSheetFor("OpenClaw")
        completeRemovalOf("openclaw", "OpenClaw", serial = 1)

        rule.onNodeWithTag("agent-details").assertDoesNotExist()
        // The old removal is never replayed.
        rule.onNodeWithText("Ghost removed").assertDoesNotExist()
    }
}
