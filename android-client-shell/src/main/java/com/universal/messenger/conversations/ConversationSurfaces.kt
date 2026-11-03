package com.universal.messenger.conversations

import android.content.Context
import android.util.Log
import com.universal.messenger.db.ChatDao
import com.universal.messenger.notifications.AwwalNotificationCenter
import com.universal.messenger.notifications.ConversationNotificationContent
import com.universal.messenger.notifications.ConversationNotificationKind
import com.universal.messenger.notifications.ConversationNotificationMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * T4 cross-track contract (spec 0.3): events that keep system surfaces (conversation
 * notifications, shortcuts, widget) in step with the app. Implementations never block and never
 * throw into callers.
 */
interface ConversationSurfaceEvents {
    fun onAgentReply(key: ConversationKey, agentName: String, conversationTitle: String, text: String, timestampMillis: Long)
    fun onApprovalRequested(
        key: ConversationKey,
        agentName: String,
        conversationTitle: String,
        approvalTitle: String,
        timestampMillis: Long
    )
    fun onUserMessageSent(key: ConversationKey, agentName: String, conversationTitle: String)
    /** Cancels that conversation's notification. */
    fun onConversationRead(key: ConversationKey)
    /** Reports shortcut usage. */
    fun onConversationOpened(key: ConversationKey)
    /** Removes the long-lived shortcut and cancels the notification. */
    fun onConversationDeleted(key: ConversationKey)
    /** Cancels all conversation notifications. */
    fun onGatewayChanged(previousGatewayConfigId: String?)
    /** Debounced widget update and dynamic shortcut set. */
    fun refreshSurfaces()
}

/**
 * App-scoped coordinator behind [ConversationSurfaceEvents] (obtained through
 * `AwwalApplication.conversationSurfaces`). Room is the source of truth: notification content is
 * always re-read from `chat_messages`, so the timeline, notification replies and the
 * notification never disagree.
 */
class ConversationSurfaces(
    context: Context,
    daoProvider: () -> ChatDao,
    val resolver: ActiveGatewayResolver = ActiveGatewayResolver.from(context),
    private val notifications: AwwalNotificationCenter = AwwalNotificationCenter.from(context),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    replySenderFactory: (ChatDao, ActiveGatewayResolver) -> ConversationReplySender = { dao, gatewayResolver ->
        ConversationReplySender.create(context, dao, gatewayResolver)
    }
) : ConversationSurfaceEvents {
    val dao: ChatDao by lazy(daoProvider)

    val replySender: ConversationReplySender by lazy { replySenderFactory(dao, resolver) }

    override fun onAgentReply(
        key: ConversationKey,
        agentName: String,
        conversationTitle: String,
        text: String,
        timestampMillis: Long
    ) {
        launchSafely {
            postConversationNow(
                key = key,
                agentName = agentName,
                conversationTitle = conversationTitle,
                kind = ConversationNotificationKind.REPLY,
                timestampMillis = timestampMillis,
                fallbackText = text
            )
            refreshNow()
        }
    }

    override fun onApprovalRequested(
        key: ConversationKey,
        agentName: String,
        conversationTitle: String,
        approvalTitle: String,
        timestampMillis: Long
    ) {
        launchSafely {
            postConversationNow(
                key = key,
                agentName = agentName,
                conversationTitle = conversationTitle,
                kind = ConversationNotificationKind.APPROVAL,
                timestampMillis = timestampMillis,
                approvalTitle = approvalTitle
            )
        }
    }

    override fun onUserMessageSent(key: ConversationKey, agentName: String, conversationTitle: String) {
        launchSafely { refreshNow() }
    }

    override fun onConversationRead(key: ConversationKey) {
        launchSafely {
            notifications.cancelConversation(key)
            refreshNow()
        }
    }

    override fun onConversationOpened(key: ConversationKey) = Unit

    override fun onConversationDeleted(key: ConversationKey) {
        launchSafely {
            notifications.cancelConversation(key)
            refreshNow()
        }
    }

    override fun onGatewayChanged(previousGatewayConfigId: String?) {
        launchSafely {
            notifications.cancelAllConversations()
            refreshNow()
        }
    }

    override fun refreshSurfaces() {
        launchSafely { refreshNow() }
    }

    /** One-shot refresh of the widget and the dynamic shortcut set (filled in by T4-F2/F3). */
    internal suspend fun refreshNow() = Unit

    /** Agent display name and conversation title from Room, for background callers (worker, receiver). */
    suspend fun labels(key: ConversationKey): Pair<String, String> {
        val agentName = runCatching {
            dao.getAgents(key.gatewayConfigId).first().firstOrNull { it.agentId == key.agentId }?.name
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: key.agentId
        val title = dao.getSession(key.gatewayConfigId, key.agentId, key.sessionId)
            ?.title?.takeIf { it.isNotBlank() } ?: agentName
        return agentName to title
    }

    /**
     * Builds the notification from Room and posts it (same tag/id → replaces). Skips a visible
     * conversation. Returns true when posted.
     */
    suspend fun postConversationNow(
        key: ConversationKey,
        agentName: String,
        conversationTitle: String,
        kind: ConversationNotificationKind,
        timestampMillis: Long,
        approvalTitle: String? = null,
        statusLine: String? = null,
        allowReply: Boolean = true,
        fallbackText: String? = null
    ): Boolean {
        if (ConversationVisibility.isVisible(key)) return false
        val session = dao.getSession(key.gatewayConfigId, key.agentId, key.sessionId)
        val lastReadAt = session?.lastReadAt ?: 0L
        var messages = dao.getRecentTextMessages(key.gatewayConfigId, key.agentId, key.sessionId, RECENT_MESSAGES)
            .asReversed()
            .mapNotNull { row ->
                row.textContent?.takeIf { it.isNotBlank() }?.let {
                    ConversationNotificationMessage(it, row.timestamp, fromAgent = row.senderType == "AGENT")
                }
            }
        if (fallbackText != null && kind == ConversationNotificationKind.REPLY &&
            messages.none { it.timestampMillis > lastReadAt && it.fromAgent }
        ) {
            messages = messages + ConversationNotificationMessage(fallbackText, maxOf(timestampMillis, lastReadAt + 1), true)
        }
        return notifications.postConversation(
            ConversationNotificationContent(
                key = key,
                agentName = agentName,
                conversationTitle = conversationTitle,
                messages = messages,
                lastReadAt = lastReadAt,
                timestampMillis = timestampMillis,
                kind = kind,
                approvalTitle = approvalTitle,
                statusLine = statusLine,
                allowReply = allowReply
            )
        )
    }

    fun cancelConversation(key: ConversationKey) = notifications.cancelConversation(key)

    private fun launchSafely(block: suspend () -> Unit): Job = scope.launch {
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // Surfaces are best effort; never crash the caller. No message text is logged.
            Log.w(TAG, "Conversation surface update failed: ${error.javaClass.simpleName}")
        }
    }

    companion object {
        private const val TAG = "ConversationSurfaces"
        private const val RECENT_MESSAGES = 8
    }
}
