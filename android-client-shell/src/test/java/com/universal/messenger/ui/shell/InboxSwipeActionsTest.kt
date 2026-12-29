package com.universal.messenger.ui.shell

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.model.InboxFilter
import com.universal.messenger.screenshots.ScreenshotSupport
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.ChatIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** T5-F1: swipe actions, Undo snackbar and accessibility custom actions on inbox rows. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xxhdpi")
class InboxSwipeActionsTest {
    @get:Rule
    val rule = createComposeRule()

    private val intents = mutableListOf<ChatIntent>()

    private fun show(
        summaries: List<AgentInboxSummary> = ScreenshotSupport.seededState().inboxSummaries,
        filter: InboxFilter = InboxFilter.All
    ) {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                HomeInboxScreen(
                    summaries = summaries,
                    inboxSearchQuery = "",
                    inboxFilter = filter,
                    onIntent = { intents += it },
                    onOpenChat = { _, _ -> },
                    hasConnectedAgents = true,
                    bottomPadding = 16.dp,
                    includeStatusBarsPadding = false
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun swipeLeftArchivesAndUndoRestores() {
        show()
        rule.onNodeWithTag("inbox-row-hermes:s2").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(listOf<ChatIntent>(ChatIntent.SetSessionArchived("hermes", "s2", true)), intents)
        rule.onNodeWithText("Chat archived").assertExists()

        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        assertEquals(ChatIntent.SetSessionArchived("hermes", "s2", false), intents.last())
    }

    @Test
    fun swipeRightTogglesPinAndResets() {
        show()
        val before = rule.onNodeWithText("Summarised today's inbox for you.").getBoundsInRoot()
        rule.onNodeWithTag("inbox-row-hermes:s2").performTouchInput { swipeRight() }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertEquals(listOf<ChatIntent>(ChatIntent.SetSessionPinned("hermes", "s2", true)), intents)
        rule.onNodeWithTag("inbox-row-hermes:s2").assertIsDisplayed()
        val after = rule.onNodeWithText("Summarised today's inbox for you.").getBoundsInRoot()
        assertEquals(before.left, after.left)
    }

    @Test
    fun archivedFilterDisablesPinSwipe() {
        val archived = ScreenshotSupport.seededState().inboxSummaries[1].copy(archived = true)
        show(summaries = listOf(archived), filter = InboxFilter.Archived)
        rule.onNodeWithTag("inbox-row-hermes:s2").performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertTrue("intents=$intents", intents.isEmpty())
    }

    @Test
    fun customActionsExposePinAndArchive() {
        show()
        // The actions must sit on the node TalkBack focuses (the merged, clickable list item),
        // not on the SwipeToDismissBox wrapper, which has no semantics of its own.
        val node = rule.onNode(
            hasAnyAncestor(hasTestTag("inbox-row-hermes:s1")) and
                SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick) and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)
        ).fetchSemanticsNode()
        assertTrue(node.config.isMergingSemanticsOfDescendants)
        val actions = node.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Unpin", "Archive"), actions.map { it.label })

        rule.runOnIdle { actions.first { it.label == "Archive" }.action() }
        rule.waitForIdle()
        assertEquals(listOf<ChatIntent>(ChatIntent.SetSessionArchived("hermes", "s1", true)), intents)
        rule.onNodeWithText("Chat archived").assertExists()
    }

    @Test
    fun secondArchiveReplacesFirstSnackbar() {
        show()
        rule.onNodeWithTag("inbox-row-hermes:s2").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.onNodeWithTag("inbox-row-openclaw:s3").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(2, intents.size)
        rule.onAllNodesWithText("Undo").fetchSemanticsNodes().let { assertEquals(1, it.size) }
    }
}
