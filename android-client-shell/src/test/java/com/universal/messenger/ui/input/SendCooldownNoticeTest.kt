package com.universal.messenger.ui.input

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.SendCooldownUi
import com.universal.messenger.prefs.GatewayCooldown
import com.universal.messenger.ui.states.LIVE_REGION_ARM_DELAY_MILLIS
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class SendCooldownNoticeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun tickingTextIsSilentAndAnnouncementIsStaticAndPolite() {
        var cooldown by mutableStateOf<SendCooldownUi?>(
            SendCooldownUi(GatewayCooldown.Reason.RATE_LIMITED, 30_000, 30_000)
        )
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                HermesInputBar(
                    placeholder = "Message",
                    attachments = emptyList(),
                    text = "draft stays",
                    onRemoveAttachment = {},
                    onSend = { _, _, _ -> },
                    sendCooldown = cooldown
                )
            }
        }
        val countdown = rule.onNodeWithTag(SendCooldownTestTags.CountdownText, useUnmergedTree = true)
            .fetchSemanticsNode()
        assertTrue(
            "countdown text must be cleared from semantics",
            countdown.config.getOrNull(SemanticsProperties.Text) == null &&
                countdown.config.getOrNull(SemanticsProperties.ContentDescription) == null
        )

        fun noticeNode() = rule.onNodeWithTag(SendCooldownTestTags.Notice).fetchSemanticsNode()
        fun notice() = noticeNode().config
        assertEquals(LiveRegionMode.Polite, notice().getOrNull(SemanticsProperties.LiveRegion))
        // Compose reports live-region changes only for nodes already on screen, so the text is
        // applied after the node exists: that change is what TalkBack announces.
        assertNull(notice().getOrNull(SemanticsProperties.ContentDescription))
        val nodeId = noticeNode().id
        rule.mainClock.advanceTimeBy(LIVE_REGION_ARM_DELAY_MILLIS + 100)
        rule.waitForIdle()
        val start = "Too many requests. You can send again in 30 seconds."
        assertEquals(listOf(start), notice().getOrNull(SemanticsProperties.ContentDescription))
        assertEquals("start announcement is a change on the same node", nodeId, noticeNode().id)

        cooldown = SendCooldownUi(GatewayCooldown.Reason.RATE_LIMITED, 30_000, 12_000)
        rule.waitForIdle()
        assertEquals("announcement is computed once", listOf(start), notice().getOrNull(SemanticsProperties.ContentDescription))

        rule.onNodeWithContentDescription("Send unavailable, rate limited").assertIsNotEnabled()

        cooldown = null
        rule.waitForIdle()
        assertEquals("the node persists into the end notice", nodeId, noticeNode().id)
        rule.mainClock.advanceTimeBy(LIVE_REGION_ARM_DELAY_MILLIS + 100)
        rule.waitForIdle()
        assertEquals(
            listOf("You can send messages again"),
            notice().getOrNull(SemanticsProperties.ContentDescription)
        )
        assertEquals("end announcement is a change on the same node", nodeId, noticeNode().id)
        rule.mainClock.advanceTimeBy(3_500)
        rule.waitForIdle()
        assertFalse(
            rule.onAllNodesWithTagExists(SendCooldownTestTags.Notice)
        )
    }

    @Test
    fun unavailableCooldownLabelsTheSendButtonWithItsCause() {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                HermesInputBar(
                    placeholder = "Message",
                    attachments = emptyList(),
                    text = "draft",
                    onRemoveAttachment = {},
                    onSend = { _, _, _ -> },
                    sendCooldown = SendCooldownUi(GatewayCooldown.Reason.UNAVAILABLE, 20_000, 20_000)
                )
            }
        }
        rule.onNodeWithContentDescription("Send unavailable, gateway busy").assertIsNotEnabled()
        assertTrue(
            rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Send unavailable, rate limited"))
                .fetchSemanticsNodes().isEmpty()
        )
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagExists(tag: String): Boolean =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
}
