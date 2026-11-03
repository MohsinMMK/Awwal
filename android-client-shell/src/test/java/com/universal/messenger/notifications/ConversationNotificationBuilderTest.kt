package com.universal.messenger.notifications

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import com.universal.messenger.conversations.ConversationKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** T4-F1: MessagingStyle conversation notification contract. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ConversationNotificationBuilderTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val key = ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", "s1")

    private fun content(
        kind: ConversationNotificationKind = ConversationNotificationKind.REPLY,
        messages: List<ConversationNotificationMessage> = listOf(
            ConversationNotificationMessage("old agent 1", 10, true),
            ConversationNotificationMessage("old user", 20, false),
            ConversationNotificationMessage("old agent 2", 30, true),
            ConversationNotificationMessage("new agent 1", 110, true),
            ConversationNotificationMessage("new agent 2", 120, true)
        ),
        approvalTitle: String? = null
    ) = ConversationNotificationContent(
        key = key,
        agentName = "Hermes",
        conversationTitle = "Deploy plan for the production cluster with a very long descriptive title",
        messages = messages,
        lastReadAt = 100,
        timestampMillis = 120,
        kind = kind,
        approvalTitle = approvalTitle
    )

    private fun build(content: ConversationNotificationContent): Notification =
        ConversationNotificationBuilder.build(context, content)

    @Test
    fun replyNotificationIsAMessagingStyleConversation() {
        val notification = build(content())
        val style = requireNotNull(
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        )
        assertEquals("Deploy plan for the production cluster with a very long desc", style.conversationTitle)
        assertEquals(60, style.conversationTitle!!.length)
        assertFalse(style.isGroupConversation)
        // Historic: up to two rows at/before lastReadAt; new: rows after it, newest last.
        assertEquals(listOf("old user", "old agent 2"), style.historicMessages.map { it.text.toString() })
        assertEquals(listOf("new agent 1", "new agent 2"), style.messages.map { it.text.toString() })
        assertEquals("Hermes", style.messages.last().person?.name)
        assertNull(style.historicMessages.first().person)
        assertEquals("You", style.user.name)

        assertEquals(key.shortcutId, NotificationCompat.getShortcutId(notification))
        assertEquals(key.shortcutId, NotificationCompat.getLocusId(notification)?.id)
        assertEquals(NotificationCompat.CATEGORY_MESSAGE, notification.category)
        assertEquals(AwwalNotificationChannels.AGENT_REPLIES, NotificationCompat.getChannelId(notification))
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, notification.visibility)
        assertEquals("New reply from Hermes", notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE))
        assertNull(notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT))
        // A new agent reply alerts even when this conversation's notification is still showing.
        assertTrue(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE == 0)
        assertTrue(notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertNotNull(notification.contentIntent)
    }

    @Test
    fun onlyAppSideRepostsAreOnlyAlertOnce() {
        val repost = build(content().copy(silentUpdate = true, statusLine = "Couldn't send: x. Open Awwal to retry."))
        assertTrue(repost.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        val approval = build(content(kind = ConversationNotificationKind.APPROVAL, approvalTitle = "Deploy"))
        assertTrue(approval.flags and Notification.FLAG_ONLY_ALERT_ONCE == 0)
    }

    @Test
    fun replyNotificationHasReplyAndMarkReadActions() {
        val notification = build(content())
        assertEquals(2, NotificationCompat.getActionCount(notification))
        val reply = requireNotNull(NotificationCompat.getAction(notification, 0))
        assertEquals("Reply", reply.title)
        assertEquals(NotificationCompat.Action.SEMANTIC_ACTION_REPLY, reply.semanticAction)
        assertFalse(reply.showsUserInterface)
        assertTrue(reply.allowGeneratedReplies)
        val remoteInput = requireNotNull(reply.remoteInputs).single()
        assertEquals(ConversationNotificationBuilder.KEY_TEXT_REPLY, remoteInput.resultKey)
        assertEquals("Message Hermes", remoteInput.label)
        val markRead = requireNotNull(NotificationCompat.getAction(notification, 1))
        assertEquals("Mark as read", markRead.title)
        assertEquals(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ, markRead.semanticAction)
        assertFalse(markRead.showsUserInterface)
        assertNull(markRead.remoteInputs)
    }

    @Test
    fun approvalVariantUsesApprovalChannelAndHasNoReply() {
        val notification = build(
            content(kind = ConversationNotificationKind.APPROVAL, approvalTitle = "Run terraform apply?")
        )
        assertEquals(AwwalNotificationChannels.AGENT_APPROVALS, NotificationCompat.getChannelId(notification))
        assertEquals(1, NotificationCompat.getActionCount(notification))
        assertEquals("Mark as read", NotificationCompat.getAction(notification, 0)?.title)
        val style = requireNotNull(
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        )
        assertEquals("Needs your approval: Run terraform apply?", style.messages.last().text.toString())
        assertEquals(
            "Approval request from Hermes",
            notification.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)
        )
    }

    @Test
    fun longMessagesAreTruncatedAndNewMessagesCapped() {
        val long = "x".repeat(5_000)
        val many = (1..8).map { ConversationNotificationMessage("$it $long", 100L + it, true) }
        val style = requireNotNull(
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(build(content(messages = many)))
        )
        assertEquals(ConversationNotificationBuilder.MAX_NEW, style.messages.size)
        assertTrue(style.messages.first().text.toString().startsWith("4 "))
        assertTrue(style.messages.all { it.text!!.length == ConversationNotificationBuilder.MAX_MESSAGE_LENGTH })
        assertTrue(style.historicMessages.isEmpty())
    }

    @Test
    fun statusLineIsAppendedAsTheNewestMessage() {
        val notification = build(content().copy(statusLine = "Gateway changed. Open Awwal to review.", allowReply = false))
        val style = requireNotNull(
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        )
        assertEquals("Gateway changed. Open Awwal to review.", style.messages.last().text.toString())
        assertEquals("Awwal", style.messages.last().person?.name)
        assertEquals(1, NotificationCompat.getActionCount(notification))
    }

    @Test
    fun twoConversationsGetDistinctPendingIntents() {
        val other = ConversationKey(TEST_GATEWAY_CONFIG_ID, "hermes", "s2")
        val first = build(content())
        val second = build(content().copy(key = other))
        assertFalse(first.contentIntent == second.contentIntent)
        assertFalse(
            NotificationCompat.getAction(first, 0)!!.actionIntent == NotificationCompat.getAction(second, 0)!!.actionIntent
        )
    }
}
