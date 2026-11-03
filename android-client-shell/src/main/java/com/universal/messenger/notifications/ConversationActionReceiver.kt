package com.universal.messenger.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import com.universal.messenger.AwwalApplication
import com.universal.messenger.R
import com.universal.messenger.conversations.ConversationKey
import com.universal.messenger.conversations.ConversationLaunchIntents
import com.universal.messenger.conversations.ConversationSurfaces
import com.universal.messenger.conversations.ReplyResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * T4-F1 notification actions (Reply, Mark as read). Registered with `exported="false"` and no
 * intent-filter, so only this app's explicit PendingIntents reach it. Work runs through
 * [goAsync] with an 8 s timeout (the broadcast limit is 10 s); the network send itself is handed
 * to WorkManager by [com.universal.messenger.conversations.ConversationReplySender].
 */
class ConversationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_REPLY && intent.action != ACTION_MARK_READ) return
        val handler = handlerFor(context) ?: return
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                withTimeout(RECEIVER_TIMEOUT_MILLIS) { handler.handle(intent) }
            } catch (error: Exception) {
                Log.w(TAG, "Notification action failed: ${error.javaClass.simpleName}")
            } finally {
                pendingResult?.finish()
            }
        }
    }

    companion object {
        const val ACTION_REPLY = "com.universal.messenger.action.CONVERSATION_REPLY"
        const val ACTION_MARK_READ = "com.universal.messenger.action.CONVERSATION_MARK_READ"
        private const val TAG = "ConversationAction"
        private const val RECEIVER_TIMEOUT_MILLIS = 8_000L
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Test seam: replaces the application's coordinator. */
        @Volatile
        internal var handlerOverride: ConversationActionHandler? = null

        private fun handlerFor(context: Context): ConversationActionHandler? =
            handlerOverride ?: (context.applicationContext as? AwwalApplication)?.let { app ->
                ConversationActionHandler(app, app.conversationSurfaces)
            }
    }
}

/** Testable body of [ConversationActionReceiver]. */
class ConversationActionHandler(
    context: Context,
    private val surfaces: ConversationSurfaces,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val appContext = context.applicationContext

    suspend fun handle(intent: Intent) {
        val key = ConversationLaunchIntents.keyFrom(intent) ?: return
        when (intent.action) {
            ConversationActionReceiver.ACTION_REPLY -> reply(key, intent)
            ConversationActionReceiver.ACTION_MARK_READ -> markRead(key)
        }
    }

    private suspend fun markRead(key: ConversationKey) {
        surfaces.dao.markSessionRead(key.gatewayConfigId, key.agentId, key.sessionId, clock())
        surfaces.cancelConversation(key)
        surfaces.refreshSurfaces()
    }

    private suspend fun reply(key: ConversationKey, intent: Intent) {
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(ConversationNotificationBuilder.KEY_TEXT_REPLY)
        val result = surfaces.replySender.send(key, text)
        val (agentName, title) = surfaces.labels(key)
        val statusLine = when (result) {
            is ReplyResult.Queued -> null
            ReplyResult.GatewayChanged -> appContext.getString(R.string.notification_reply_gateway_changed)
            ReplyResult.BlockedByUpdate -> appContext.getString(R.string.notification_reply_update_blocked)
            ReplyResult.ConversationUnavailable -> appContext.getString(R.string.notification_reply_unavailable)
            ReplyResult.Invalid -> appContext.getString(
                R.string.notification_reply_failed,
                appContext.getString(R.string.notification_reply_invalid)
            )
        }
        // Keep the notification and append the reply (or the failure) rather than cancelling it,
        // as the build-notification guide prescribes for messaging apps.
        surfaces.postConversationNow(
            key = key,
            agentName = agentName,
            conversationTitle = title,
            kind = ConversationNotificationKind.REPLY,
            timestampMillis = clock(),
            statusLine = statusLine,
            allowReply = result != ReplyResult.ConversationUnavailable && result != ReplyResult.GatewayChanged
        )
        if (result is ReplyResult.Queued) {
            surfaces.onUserMessageSent(key, agentName, title)
        }
    }
}
