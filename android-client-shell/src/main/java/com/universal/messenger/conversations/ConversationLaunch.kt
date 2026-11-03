package com.universal.messenger.conversations

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutManagerCompat
import com.universal.messenger.MainActivity

/** Where a launch into a specific conversation came from (T4). */
enum class LaunchSource { NOTIFICATION, SHORTCUT, WIDGET, SHARE_TARGET }

/** A request to open Awwal on a conversation or a new chat. Requests only navigate. */
sealed interface ConversationLaunchRequest {
    val source: LaunchSource

    data class OpenConversation(
        val key: ConversationKey,
        override val source: LaunchSource
    ) : ConversationLaunchRequest

    data class NewChat(override val source: LaunchSource) : ConversationLaunchRequest
}

/** Result of checking an [ConversationLaunchRequest.OpenConversation] against the active gateway and Room. */
enum class ConversationLaunchValidation { VALID, DIFFERENT_GATEWAY, UNAVAILABLE }

/**
 * Explicit launch intents into [MainActivity] (T4 contract 0.2). No intent-filter is added, so
 * only explicit intents reach these actions. The data URI makes two conversations' intents
 * differ under [Intent.filterEquals] (extras are ignored there), so their PendingIntents never
 * collide.
 */
object ConversationLaunchIntents {
    const val ACTION_OPEN_CONVERSATION = "com.universal.messenger.action.OPEN_CONVERSATION"
    const val ACTION_NEW_CHAT = "com.universal.messenger.action.NEW_CHAT"
    const val EXTRA_GATEWAY_CONFIG_ID = "com.universal.messenger.extra.GATEWAY_CONFIG_ID"
    const val EXTRA_AGENT_ID = "com.universal.messenger.extra.AGENT_ID"
    const val EXTRA_SESSION_ID = "com.universal.messenger.extra.SESSION_ID"
    const val EXTRA_LAUNCH_SOURCE = "com.universal.messenger.extra.LAUNCH_SOURCE"
    const val INTERNAL_SCHEME = "awwal-internal"
    private const val CONVERSATION_HOST = "conversation"

    fun conversationUri(key: ConversationKey): Uri =
        Uri.Builder().scheme(INTERNAL_SCHEME).authority(CONVERSATION_HOST).appendPath(key.shortcutId).build()

    fun openConversation(context: Context, key: ConversationKey, source: LaunchSource): Intent =
        Intent(ACTION_OPEN_CONVERSATION)
            .setComponent(ComponentName(context.packageName, MainActivity::class.java.name))
            .setData(conversationUri(key))
            .putKeyExtras(key)
            .putExtra(EXTRA_LAUNCH_SOURCE, source.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun newChat(context: Context, source: LaunchSource): Intent =
        Intent(ACTION_NEW_CHAT)
            .setComponent(ComponentName(context.packageName, MainActivity::class.java.name))
            .putExtra(EXTRA_LAUNCH_SOURCE, source.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    internal fun Intent.putKeyExtras(key: ConversationKey): Intent =
        putExtra(EXTRA_GATEWAY_CONFIG_ID, key.gatewayConfigId)
            .putExtra(EXTRA_AGENT_ID, key.agentId)
            .putExtra(EXTRA_SESSION_ID, key.sessionId)

    /** Reads the key extras of an internal intent (launch, notification actions); null when invalid. */
    fun keyFrom(intent: Intent?): ConversationKey? {
        intent ?: return null
        val key = ConversationKey.orNull(
            intent.getStringExtra(EXTRA_GATEWAY_CONFIG_ID),
            intent.getStringExtra(EXTRA_AGENT_ID),
            intent.getStringExtra(EXTRA_SESSION_ID)
        ) ?: return null
        // The data URI must name the same conversation as the extras.
        val data = intent.data
        if (data != null && data != conversationUri(key)) return null
        return key
    }

    /**
     * Parses an incoming activity intent. Only explicit intents to [MainActivity] with one of the
     * two actions are recognised; any other intent returns null and the existing handlers run.
     * Text extras are never read, so a launch can never prefill or send a message.
     */
    fun parse(
        context: Context,
        intent: Intent?,
        resolveShortcut: (String) -> ConversationKey? = { ConversationShortcutPublisher(context).resolve(it) }
    ): ConversationLaunchRequest? {
        intent ?: return null
        // T4-F2 Direct Share: the Sharesheet adds EXTRA_SHORTCUT_ID to ACTION_SEND(_MULTIPLE).
        // Unknown ids return null and the existing share flow runs unchanged.
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val shortcutId = intent.getStringExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID)
                ?.takeIf { it.isNotBlank() } ?: return null
            val key = resolveShortcut(shortcutId) ?: return null
            return ConversationLaunchRequest.OpenConversation(key, LaunchSource.SHARE_TARGET)
        }
        val component = intent.component ?: return null
        if (component.packageName != context.packageName || component.className != MainActivity::class.java.name) {
            return null
        }
        val source = intent.getStringExtra(EXTRA_LAUNCH_SOURCE)
            ?.let { name -> LaunchSource.entries.firstOrNull { it.name == name } }
        return when (intent.action) {
            ACTION_OPEN_CONVERSATION -> {
                val key = keyFrom(intent) ?: return null
                if (intent.data == null) return null
                ConversationLaunchRequest.OpenConversation(key, source ?: LaunchSource.SHORTCUT)
            }
            ACTION_NEW_CHAT -> ConversationLaunchRequest.NewChat(source ?: LaunchSource.SHORTCUT)
            else -> null
        }
    }
}
