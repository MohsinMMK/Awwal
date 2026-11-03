package com.universal.messenger.notifications

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import androidx.compose.ui.graphics.toArgb
import com.universal.messenger.R
import com.universal.messenger.conversations.ConversationKey
import com.universal.messenger.conversations.ConversationLaunchIntents
import com.universal.messenger.conversations.ConversationLaunchIntents.putKeyExtras
import com.universal.messenger.conversations.LaunchSource
import com.universal.messenger.ui.theme.agentVisualIdentityFor
import java.util.concurrent.ConcurrentHashMap

/** One text line of a conversation notification; [fromAgent] false means the user wrote it. */
data class ConversationNotificationMessage(
    val text: String,
    val timestampMillis: Long,
    val fromAgent: Boolean
)

enum class ConversationNotificationKind { REPLY, APPROVAL }

/** Everything [ConversationNotificationBuilder] needs; built from Room by `ConversationSurfaces`. */
data class ConversationNotificationContent(
    val key: ConversationKey,
    val agentName: String,
    val conversationTitle: String,
    /** Oldest first. */
    val messages: List<ConversationNotificationMessage>,
    val lastReadAt: Long,
    val timestampMillis: Long,
    val kind: ConversationNotificationKind = ConversationNotificationKind.REPLY,
    val approvalTitle: String? = null,
    /** App-side status line (e.g. a failed notification reply), shown as the newest message. */
    val statusLine: String? = null,
    val allowReply: Boolean = true,
    /**
     * App-side re-post of a notification that is already showing (notification-reply echo or
     * failure line): `setOnlyAlertOnce` so it does not sound again. New agent replies and
     * approvals keep this false and alert normally.
     */
    val silentUpdate: Boolean = false
)

/**
 * Builds conversation notifications (T4-F1) per the conversations and build-notification guides:
 * [NotificationCompat.MessagingStyle] with history, a long-lived shortcut id and locus id,
 * `CATEGORY_MESSAGE`, private lock-screen visibility with a public version, and at most two
 * actions (Reply with [RemoteInput], Mark as read) that never duplicate the tap target.
 * Pure: it only reads resources and creates explicit PendingIntents.
 */
object ConversationNotificationBuilder {
    const val NOTIFICATION_ID = 4200
    const val KEY_TEXT_REPLY = "com.universal.messenger.extra.TEXT_REPLY"
    const val MAX_TITLE_LENGTH = 60
    const val MAX_MESSAGE_LENGTH = 1_000
    const val MAX_HISTORIC = 2
    const val MAX_NEW = 5
    private const val USER_PERSON_KEY = "awwal:user"
    private const val SYSTEM_PERSON_KEY = "awwal:system"

    fun build(
        context: Context,
        content: ConversationNotificationContent,
        avatar: IconCompat? = ConversationAvatars.icon(context, content.key.agentId, content.agentName)
    ): Notification {
        val key = content.key
        val userPerson = Person.Builder()
            .setName(context.getString(R.string.notification_you))
            .setKey(USER_PERSON_KEY)
            .build()
        val agentPerson = ConversationAvatars.agentPerson(key.agentId, content.agentName, avatar)
        val style = NotificationCompat.MessagingStyle(userPerson)
            .setConversationTitle(content.conversationTitle.take(MAX_TITLE_LENGTH))
            .setGroupConversation(false)
        val approvalText = content.approvalTitle
            ?.takeIf { content.kind == ConversationNotificationKind.APPROVAL }
            ?.let { context.getString(R.string.notification_approval_message, it) }
        val (historic, unread) = split(content, approvalText)
        historic.forEach { style.addHistoricMessage(it.toStyleMessage(agentPerson)) }
        unread.forEach { style.addMessage(it.toStyleMessage(agentPerson)) }
        content.statusLine?.let { line ->
            val systemPerson = Person.Builder()
                .setName(context.getString(R.string.app_name))
                .setKey(SYSTEM_PERSON_KEY)
                .setBot(true)
                .build()
            style.addMessage(line, content.timestampMillis, systemPerson)
        }

        val channel = when (content.kind) {
            ConversationNotificationKind.REPLY -> AwwalNotificationChannels.AGENT_REPLIES
            ConversationNotificationKind.APPROVAL -> AwwalNotificationChannels.AGENT_APPROVALS
        }
        val publicText = when (content.kind) {
            ConversationNotificationKind.REPLY -> context.getString(R.string.notification_public_reply, content.agentName)
            ConversationNotificationKind.APPROVAL -> context.getString(R.string.notification_public_approval, content.agentName)
        }
        val publicVersion = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_awwal)
            .setContentTitle(publicText)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()

        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_awwal)
            .setStyle(style)
            .setShortcutId(key.shortcutId)
            .setLocusId(key.locusId())
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .addPerson(agentPerson)
            .setContentIntent(contentIntent(context, key))
            .setAutoCancel(true)
            // Only app-side re-posts are quiet; a new agent message in a conversation whose
            // notification is still showing must alert again (build-notification guide).
            .setOnlyAlertOnce(content.silentUpdate)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setWhen(content.timestampMillis)
            .setShowWhen(true)
            // Pre-O parity only; channel importance governs on API 26+.
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        // A new run would be rejected while one waits for approval, so approvals get no Reply.
        if (content.allowReply && content.kind == ConversationNotificationKind.REPLY) {
            builder.addAction(replyAction(context, key, content.agentName))
        }
        builder.addAction(markReadAction(context, key))
        return builder.build()
    }

    /** Historic = up to 2 rows at/before [ConversationNotificationContent.lastReadAt]; unread = up to 5 after it. */
    internal fun split(
        content: ConversationNotificationContent,
        approvalText: String? = null
    ): Pair<List<ConversationNotificationMessage>, List<ConversationNotificationMessage>> {
        val ordered = content.messages.sortedBy { it.timestampMillis }
        val historic = ordered.filter { it.timestampMillis <= content.lastReadAt }.takeLast(MAX_HISTORIC)
        val unread = ordered.filter { it.timestampMillis > content.lastReadAt }.toMutableList()
        if (approvalText != null) {
            unread += ConversationNotificationMessage(approvalText, content.timestampMillis, fromAgent = true)
        }
        return historic to unread.takeLast(MAX_NEW)
    }

    private fun ConversationNotificationMessage.toStyleMessage(agent: Person): NotificationCompat.MessagingStyle.Message {
        val body = text.take(MAX_MESSAGE_LENGTH)
        return NotificationCompat.MessagingStyle.Message(body, timestampMillis, if (fromAgent) agent else null)
    }

    private fun contentIntent(context: Context, key: ConversationKey): PendingIntent =
        PendingIntent.getActivity(
            context,
            key.requestCode,
            ConversationLaunchIntents.openConversation(context, key, LaunchSource.NOTIFICATION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun actionIntent(context: Context, key: ConversationKey, action: String): Intent =
        Intent(context, ConversationActionReceiver::class.java)
            .setAction(action)
            .setData(ConversationLaunchIntents.conversationUri(key))
            .putKeyExtras(key)

    private fun replyAction(context: Context, key: ConversationKey, agentName: String): NotificationCompat.Action {
        // RemoteInput requires a mutable PendingIntent; it stays explicit (Android 12 rules).
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            key.requestCode,
            actionIntent(context, key, ConversationActionReceiver.ACTION_REPLY),
            PendingIntent.FLAG_UPDATE_CURRENT or mutable
        )
        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel(context.getString(R.string.notification_reply_label, agentName))
            .build()
        return NotificationCompat.Action.Builder(
            R.drawable.ic_reply,
            context.getString(R.string.notification_action_reply),
            replyPendingIntent
        )
            .addRemoteInput(remoteInput)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .setAllowGeneratedReplies(true)
            .build()
    }

    private fun markReadAction(context: Context, key: ConversationKey): NotificationCompat.Action {
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            key.requestCode,
            actionIntent(context, key, ConversationActionReceiver.ACTION_MARK_READ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Action.Builder(
            R.drawable.ic_mark_chat_read,
            context.getString(R.string.notification_action_mark_read),
            pendingIntent
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .setShowsUserInterface(false)
            .build()
    }
}

/**
 * Agent avatars for notifications and shortcuts: a 108dp adaptive bitmap filled with the agent's
 * container colour and initials inside the 72dp safe zone (Direct Share / conversation guides).
 * Generated locally (no network images) and cached per agent.
 */
object ConversationAvatars {
    private const val CANVAS_DP = 108
    private const val SAFE_ZONE_DP = 72
    private val cache = ConcurrentHashMap<String, Bitmap>()

    fun bitmap(context: Context, agentId: String, agentName: String): Bitmap {
        val identity = agentVisualIdentityFor(agentId, agentName)
        return cache.getOrPut("$agentId\u0000${identity.initials}") {
            val density = context.resources.displayMetrics.density
            val size = (CANVAS_DP * density).toInt().coerceAtLeast(1)
            val bitmap = createBitmap(size, size)
            val canvas = Canvas(bitmap)
            canvas.drawColor(identity.container.toArgb())
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = identity.accent.toArgb()
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
                // About half the safe zone keeps one or two glyphs well inside it.
                textSize = SAFE_ZONE_DP * density * 0.5f
            }
            val baseline = size / 2f - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(identity.initials, size / 2f, baseline, paint)
            bitmap
        }
    }

    fun icon(context: Context, agentId: String, agentName: String): IconCompat =
        IconCompat.createWithAdaptiveBitmap(bitmap(context, agentId, agentName))

    /** The agent [Person] shared by conversation notifications and conversation shortcuts. */
    fun agentPerson(agentId: String, agentName: String, icon: IconCompat?): Person =
        Person.Builder()
            .setName(agentName)
            .setKey("awwal:agent:$agentId")
            .setBot(true)
            .apply { icon?.let(::setIcon) }
            .build()
}
