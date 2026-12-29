package com.universal.messenger.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.LiveStreamConnectionUi
import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.RunPhaseUi
import com.universal.messenger.ui.chat.ChatTestTags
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
class RunActivityRowConnectionTest {
    @get:Rule
    val rule = createComposeRule()

    private val running = RunActivityUiState(
        stableId = "run-1",
        messageId = 1,
        phase = RunPhaseUi.RUNNING,
        headline = "Hermes is responding",
        startedAt = 0L,
        updatedAt = 0L
    )

    @Test
    fun reconnectingStateIsAnnouncedOnceAndTheAttemptCounterIsSilent() {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                RunActivityRow(
                    activity = running,
                    hasVisibleReply = true,
                    isPolling = false,
                    liveConnection = LiveStreamConnectionUi.Reconnecting(2, 6)
                )
            }
        }
        val row = rule.onNodeWithTag(ChatTestTags.ActivityRow).fetchSemanticsNode()
        assertEquals(
            "reconnecting to live stream, details collapsed",
            row.config.getOrNull(SemanticsProperties.StateDescription)
        )
        val attempt = rule.onNodeWithTag(RunActivityTestTags.LiveAttempt, useUnmergedTree = true).fetchSemanticsNode()
        assertNull(attempt.config.getOrNull(SemanticsProperties.Text))
        assertTrue(runActivityShowsLoader(RunPhaseUi.RUNNING, true, false, LiveStreamConnectionUi.Reconnecting(1, 6)))
    }

    @Test
    fun liveStateIsIgnoredForPersistedReconnectingRuns() {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                RunActivityRow(
                    activity = running.copy(phase = RunPhaseUi.RECONNECTING),
                    hasVisibleReply = true,
                    isPolling = true,
                    liveConnection = LiveStreamConnectionUi.WaitingForNetwork
                )
            }
        }
        val row = rule.onNodeWithTag(ChatTestTags.ActivityRow).fetchSemanticsNode()
        assertEquals("reconnecting, details collapsed", row.config.getOrNull(SemanticsProperties.StateDescription))
    }
}
