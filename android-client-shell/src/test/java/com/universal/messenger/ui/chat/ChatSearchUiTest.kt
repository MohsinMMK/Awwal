package com.universal.messenger.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w412dp-h892dp-xxhdpi")
class ChatSearchUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var listState: LazyListState

    private val messages = buildList {
        add(ChatMessageUi("user-1", ChatMessageAuthor.User, "Is the gateway healthy?", "09:00", messageId = 1))
        add(ChatMessageUi("agent-2", ChatMessageAuthor.Assistant, "The **gateway** is fine; gateway RPC took 42 ms.", "09:01", authorLabel = "Hermes", messageId = 2))
        (3..14).forEach { index ->
            add(
                ChatMessageUi(
                    "agent-$index",
                    if (index % 2 == 0) ChatMessageAuthor.Assistant else ChatMessageAuthor.User,
                    "Filler message number $index about the weather and other topics.",
                    "09:${10 + index}",
                    authorLabel = "Hermes",
                    messageId = index
                )
            )
        }
    }

    private fun show() {
        rule.setContent {
            UniversalMessengerTheme {
                listState = rememberLazyListState()
                ChatShell(
                    activeAgentName = "Hermes",
                    messages = messages,
                    listState = listState,
                    searchEnabled = true
                )
            }
        }
        rule.waitForIdle()
    }

    private fun openAndType(query: String) {
        rule.onNodeWithTag(ChatTestTags.SearchAction).performClick()
        rule.waitForIdle()
        rule.onNode(isFocused() and hasSetTextAction()).performTextInput(query)
        rule.mainClock.advanceTimeBy(200)
        rule.waitForIdle()
    }

    private fun waitForCount(text: String) {
        rule.waitUntil(5_000) {
            rule.onAllNodes(hasTestTag(ChatTestTags.SearchMatchCount) and hasText(text))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun countNode() = rule.onNodeWithTag(ChatTestTags.SearchMatchCount)

    @Test
    fun searchActionFocusesTheField() {
        show()
        rule.onNodeWithTag(ChatTestTags.SearchAction).performClick()
        rule.waitForIdle()
        rule.onNode(isFocused() and hasSetTextAction()).assertExists()
        rule.onNodeWithTag(ChatTestTags.SearchFullScreen, useUnmergedTree = true).assertExists()
    }

    @Test
    fun typingShowsADebouncedPoliteCount() {
        show()
        openAndType("gateway")
        waitForCount("3 matches in 2 messages")
        countNode().assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        rule.onNodeWithTag(ChatTestTags.SearchResults).assertExists()
    }

    @Test
    fun selectingAResultCollapsesScrollsAndNavigatesWithWrap() {
        show()
        openAndType("gateway")
        waitForCount("3 matches in 2 messages")
        // Hits are newest first: the oldest message ("Is the gateway healthy?") holds match 1.
        rule.onNode(hasText("Is the gateway healthy?") and hasClickActionCompat()).performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        waitForCount("1 of 3")
        countNode().assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        rule.waitUntil(5_000) { listState.firstVisibleItemIndex == 1 }
        assertEquals(1, listState.firstVisibleItemIndex)

        rule.onNodeWithTag(ChatTestTags.SearchNext).performClick()
        countNode().assertTextEquals("2 of 3")
        rule.onNodeWithTag(ChatTestTags.SearchPrevious).performClick()
        rule.onNodeWithTag(ChatTestTags.SearchPrevious).performClick()
        countNode().assertTextEquals("3 of 3")
    }

    @Test
    fun currentMatchSurvivesActivityRecreation() {
        val tester = StateRestorationTester(rule)
        tester.setContent {
            UniversalMessengerTheme {
                listState = rememberLazyListState()
                ChatShell(activeAgentName = "Hermes", messages = messages, listState = listState, searchEnabled = true)
            }
        }
        rule.waitForIdle()
        openAndType("gateway")
        waitForCount("3 matches in 2 messages")
        rule.onNode(hasText("Is the gateway healthy?") and hasClickActionCompat()).performClick()
        rule.mainClock.advanceTimeBy(1_000)
        waitForCount("1 of 3")
        rule.onNodeWithTag(ChatTestTags.SearchNext).performClick()
        countNode().assertTextEquals("2 of 3")

        // A window-size-class change recreates the activity: the query and the current match come back.
        tester.emulateSavedInstanceStateRestore()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        waitForCount("2 of 3")
    }

    @Test
    fun largeFontMovesThePositionIntoTheFieldState() {
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(density.density, fontScale = 2f)
            ) {
                UniversalMessengerTheme {
                    listState = rememberLazyListState()
                    ChatShell(activeAgentName = "Hermes", messages = messages, listState = listState, searchEnabled = true)
                }
            }
        }
        rule.waitForIdle()
        openAndType("gateway")
        waitForCount("3 matches in 2 messages")
        rule.onNode(hasText("Is the gateway healthy?") and hasClickActionCompat()).performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()

        rule.waitUntil(5_000) {
            rule.onAllNodes(
                hasTestTag(ChatTestTags.SearchBar) and
                    SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "1 of 3")
            ).fetchSemanticsNodes().isNotEmpty()
        }
        // The visible label gives its room to the query; Previous/Next stay.
        assertTrue(rule.onAllNodes(hasTestTag(ChatTestTags.SearchMatchCount)).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag(ChatTestTags.SearchNext).assertIsEnabled()
    }

    @Test
    fun searchMatchKeySaverRoundTrips() {
        val key = SearchMatchKey("agent-2", 1, 17)
        val scope = object : androidx.compose.runtime.saveable.SaverScope {
            override fun canBeSaved(value: Any): Boolean = true
        }
        val saved = with(SearchMatchKeySaver) { scope.save(key) }
        assertEquals(key, SearchMatchKeySaver.restore(requireNotNull(saved)))
        val savedNull = with(SearchMatchKeySaver) { scope.save(null) }
        assertEquals(null, savedNull?.let { SearchMatchKeySaver.restore(it) })
    }

    @Test
    fun backExitsSearchAndRestoresTheHeader() {
        show()
        openAndType("gateway")
        waitForCount("3 matches in 2 messages")
        rule.onNode(hasText("Is the gateway healthy?") and hasClickActionCompat()).performClick()
        rule.mainClock.advanceTimeBy(1_000)
        waitForCount("1 of 3")

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()

        rule.onNodeWithTag(ChatTestTags.SearchAction).assertExists()
        assertTrue(!rule.activity.isFinishing)
    }

    @Test
    fun noMatchQueryDisablesNavigation() {
        show()
        openAndType("zebra")
        waitForCount("No matches")
        // IME Search collapses the bar (there is no match to jump to).
        rule.onNode(isFocused() and hasSetTextAction()).performImeAction()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        rule.onNodeWithTag(ChatTestTags.SearchPrevious).assertIsNotEnabled()
        rule.onNodeWithTag(ChatTestTags.SearchNext).assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = "w840dp-h900dp-xhdpi")
    fun mediumWidthUsesTheDockedBar() {
        show()
        rule.onNodeWithTag(ChatTestTags.SearchAction).performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        rule.onNodeWithTag(ChatTestTags.SearchDocked, useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(ChatTestTags.SearchFullScreen, useUnmergedTree = true).assertDoesNotExist()
    }

    private fun hasClickActionCompat() = androidx.compose.ui.test.hasClickAction()

    @Suppress("unused")
    private fun enabled() = rule.onNodeWithTag(ChatTestTags.SearchNext).assertIsEnabled()
}
