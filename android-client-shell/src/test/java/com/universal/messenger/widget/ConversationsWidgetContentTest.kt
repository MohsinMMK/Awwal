package com.universal.messenger.widget

import android.content.Context
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.testing.unit.hasStartActivityClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasContentDescriptionEqualTo
import androidx.glance.testing.unit.hasTestTag
import androidx.glance.testing.unit.hasText
import androidx.glance.testing.unit.hasTextEqualTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.conversations.ConversationKey
import com.universal.messenger.conversations.ConversationLaunchIntents
import com.universal.messenger.conversations.LaunchSource
import com.universal.messenger.conversations.WidgetRow
import com.universal.messenger.conversations.WidgetState
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * T4-F3 widget UI with the official Glance unit-test API
 * (https://developer.android.com/develop/ui/compose/glance/testing). Tests do not click; they
 * assert the explicit start-activity actions.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ConversationsWidgetContentTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = 1_800_000_000_000L
    private val deploy = WidgetRow(
        key = ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", "s1"),
        title = "Deploy plan",
        agentName = "Hermes",
        preview = "Deployment finished.",
        lastActivityAt = now - 5 * 60_000,
        unreadCount = 2,
        pinned = true
    )
    private val research = WidgetRow(
        key = ConversationKey(TEST_GATEWAY_CONFIG_ID, "openclaw", "s3"),
        title = "Research",
        agentName = "OpenClaw",
        preview = "I couldn't reach the browser tool.",
        lastActivityAt = now - 2 * 60 * 60_000,
        unreadCount = 0,
        pinned = false
    )

    private fun render(state: WidgetState, size: DpSize = DpSize(250.dp, 250.dp), block: androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest.() -> Unit) =
        runGlanceAppWidgetUnitTest {
            setContext(context)
            setAppWidgetSize(size)
            provideComposable { GlanceTheme { ConversationsWidgetContent(state, nowMillis = now) } }
            block()
        }

    @Test
    fun contentShowsRowsWithExplicitOpenActionsAndUnreadCount() = render(WidgetState.Content(listOf(deploy, research), true)) {
        onNode(hasText("Awwal chats")).assertExists()
        onNode(hasTestTag(ConversationsWidgetTags.row(deploy)))
            .assert(
                hasStartActivityClickAction(
                    ConversationLaunchIntents.openConversation(context, deploy.key, LaunchSource.WIDGET)
                )
            )
        onNode(hasTestTag(ConversationsWidgetTags.row(research)))
            .assert(
                hasStartActivityClickAction(
                    ConversationLaunchIntents.openConversation(context, research.key, LaunchSource.WIDGET)
                )
            )
        onNode(hasText("Deploy plan")).assertExists()
        onNode(hasText("Hermes · 5 minutes ago")).assertExists()
        onNode(hasText("Deployment finished.")).assertExists()
        onNode(hasTextEqualTo("2")).assertExists()
        onNode(hasContentDescriptionEqualTo("Deploy plan, Hermes, 5 minutes ago, 2 unread")).assertExists()
        onNode(hasContentDescriptionEqualTo("Research, OpenClaw, 2 hours ago")).assertExists()
    }

    @Test
    fun newChatButtonStartsANewChatExplicitly() = render(WidgetState.Content(listOf(deploy), true)) {
        onNode(hasTestTag(ConversationsWidgetTags.NEW_CHAT))
            .assert(hasStartActivityClickAction(ConversationLaunchIntents.newChat(context, LaunchSource.WIDGET)))
    }

    @Test
    fun previewsHideWhenTheSettingIsOff() = render(WidgetState.Content(listOf(deploy), showPreviews = false)) {
        onNode(hasText("Deploy plan")).assertExists()
        onNode(hasText("Deployment finished.")).assertDoesNotExist()
    }

    @Test
    fun smallestSizeKeepsHeaderAndRowsButDropsPreviews() =
        render(WidgetState.Content(listOf(deploy, research), true), size = DpSize(110.dp, 110.dp)) {
            onNode(hasText("Awwal chats")).assertExists()
            onNode(hasTestTag(ConversationsWidgetTags.row(deploy))).assertExists()
            onNode(hasTestTag(ConversationsWidgetTags.row(research))).assertExists()
            onNode(hasText("Deployment finished.")).assertDoesNotExist()
        }

    @Test
    fun notConnectedOffersOpenAwwal() = render(WidgetState.NotConnected) {
        onNode(hasText("Connect Awwal to see your conversations")).assertExists()
        onNode(hasText("Open Awwal")).assertExists()
        onNode(hasTestTag(ConversationsWidgetTags.ACTION)).assert(hasStartActivityClickAction(openAppIntent(context)))
    }

    @Test
    fun emptyOffersNewChat() = render(WidgetState.Empty) {
        onNode(hasText("No conversations yet")).assertExists()
        onNode(hasTestTag(ConversationsWidgetTags.ACTION))
            .assert(hasStartActivityClickAction(ConversationLaunchIntents.newChat(context, LaunchSource.WIDGET)))
    }

    @Test
    fun errorIsShownInTheWidget() = render(WidgetState.Error) {
        onNode(hasText("Can't load conversations")).assertExists()
        onNode(hasText("Open Awwal")).assertExists()
    }
}
