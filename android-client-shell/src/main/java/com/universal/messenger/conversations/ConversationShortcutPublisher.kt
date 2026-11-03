package com.universal.messenger.conversations

import android.content.Context
import android.os.PersistableBundle
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import com.universal.messenger.R
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.notifications.ConversationAvatars

/**
 * T4-F2 conversation shortcuts: launcher (long-press) shortcuts, Direct Share targets and pinned
 * shortcuts, all through [ShortcutManagerCompat]. Shortcut ids are [ConversationKey.shortcutId]
 * and never change. Every call is best effort: platform failures and rate limiting are logged
 * (no titles or text) and never thrown.
 */
class ConversationShortcutPublisher(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val appContext = context.applicationContext

    /** Pure builder (unit tested). */
    fun buildShortcut(
        key: ConversationKey,
        agentName: String,
        title: String,
        rank: Int = 0,
        capability: String? = null
    ): ShortcutInfoCompat {
        val cleanTitle = title.trim().ifBlank { agentName }
        val icon = ConversationAvatars.icon(appContext, key.agentId, agentName)
        return ShortcutInfoCompat.Builder(appContext, key.shortcutId)
            .setShortLabel(shortLabel(cleanTitle, agentName))
            .setLongLabel(longLabel(cleanTitle))
            .setIntent(ConversationLaunchIntents.openConversation(appContext, key, LaunchSource.SHORTCUT))
            .setIcon(icon)
            .setPerson(ConversationAvatars.agentPerson(key.agentId, agentName, icon))
            .setLongLived(true)
            .setIsConversation()
            .setLocusId(key.locusId())
            .setRank(rank)
            .setExtras(
                PersistableBundle().apply {
                    putString(EXTRA_GATEWAY_CONFIG_ID, key.gatewayConfigId)
                    putString(EXTRA_AGENT_ID, key.agentId)
                    putString(EXTRA_SESSION_ID, key.sessionId)
                }
            )
            .apply {
                // Share consumption is Hermes-only today; other agents are launcher-only.
                if (key.agentId == HERMES_AGENT_ID) setCategories(setOf(SHARE_TARGET_CATEGORY))
                capability?.let { addCapabilityBinding(it) }
            }
            .build()
    }

    /**
     * Publishes the recent set (non-archived, active in the last 30 days, pinned first then most
     * recent, at most 3 so 1 static + 3 dynamic ≤ 4) with `setDynamicShortcuts`, only when the
     * `(id, label, rank)` list changed and the API is not rate limited. Returns true when published.
     */
    fun publishRecent(gatewayConfigId: String, summaries: List<AgentInboxSummary>): Boolean = guarded(false) {
        val shortcuts = recentSet(gatewayConfigId, summaries)
        val wanted = shortcuts.map { Triple(it.id, it.shortLabel.toString(), it.rank) }
        val current = ShortcutManagerCompat.getDynamicShortcuts(appContext)
            .sortedBy { it.rank }
            .map { Triple(it.id, it.shortLabel.toString(), it.rank) }
        if (wanted == current) return@guarded false
        if (ShortcutManagerCompat.isRateLimitingActive(appContext)) return@guarded false
        ShortcutManagerCompat.setDynamicShortcuts(appContext, shortcuts)
    }

    internal fun recentSet(gatewayConfigId: String, summaries: List<AgentInboxSummary>): List<ShortcutInfoCompat> {
        val now = clock()
        val cap = recentCap()
        return summaries
            .asSequence()
            .filter { !it.archived && now - it.lastActivityAt <= STALE_AFTER_MILLIS }
            .sortedWith(compareByDescending<AgentInboxSummary> { it.pinned }.thenByDescending { it.lastActivityAt })
            .mapNotNull { summary ->
                ConversationKey.orNull(gatewayConfigId, summary.agentId, summary.sessionId)?.let { it to summary }
            }
            .take(cap)
            .mapIndexed { index, (key, summary) ->
                buildShortcut(key, summary.agentName, summary.sessionTitle, rank = index)
            }
            .toList()
    }

    /**
     * Re-pushes a conversation on every sent/received message with the matching capability
     * binding (Direct Share guide), then trims the dynamic set back to the cap.
     */
    fun pushUsage(key: ConversationKey, agentName: String, title: String, outgoing: Boolean) = guarded(Unit) {
        val capability = if (outgoing) CAPABILITY_SEND_MESSAGE else CAPABILITY_RECEIVE_MESSAGE
        ShortcutManagerCompat.pushDynamicShortcut(
            appContext,
            buildShortcut(key, agentName, title, rank = 0, capability = capability)
        )
        val dynamic = ShortcutManagerCompat.getDynamicShortcuts(appContext).sortedBy { it.rank }
        val cap = recentCap()
        if (dynamic.size > cap) {
            // Removing a dynamic shortcut keeps the system's cached copy used by notifications.
            ShortcutManagerCompat.removeDynamicShortcuts(appContext, dynamic.drop(cap).map { it.id })
        }
    }

    fun reportUsed(key: ConversationKey) = guarded(Unit) {
        ShortcutManagerCompat.reportShortcutUsed(appContext, key.shortcutId)
    }

    /** The conversation no longer exists: remove it everywhere and disable pinned copies. */
    fun remove(key: ConversationKey) = guarded(Unit) {
        val ids = listOf(key.shortcutId)
        ShortcutManagerCompat.removeDynamicShortcuts(appContext, ids)
        // Also drops the cached long-lived copy (API 30+), so the Sharesheet stops offering it.
        ShortcutManagerCompat.removeLongLivedShortcuts(appContext, ids)
        ShortcutManagerCompat.disableShortcuts(appContext, ids, appContext.getString(R.string.shortcut_disabled_deleted))
    }

    fun isPinSupported(): Boolean = guarded(false) { ShortcutManagerCompat.isRequestPinShortcutSupported(appContext) }

    /** Asks the launcher to pin; the system shows its own confirmation (no callback on refusal). */
    fun requestPin(key: ConversationKey, agentName: String, title: String): Boolean = guarded(false) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(appContext)) return@guarded false
        ShortcutManagerCompat.requestPinShortcut(appContext, buildShortcut(key, agentName, title), null)
    }

    /** Resolves a Direct Share `EXTRA_SHORTCUT_ID` to its conversation (dynamic, cached or pinned). */
    fun resolve(shortcutId: String): ConversationKey? = guarded(null) {
        ShortcutManagerCompat.getShortcuts(
            appContext,
            ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or ShortcutManagerCompat.FLAG_MATCH_CACHED or
                ShortcutManagerCompat.FLAG_MATCH_PINNED
        ).firstOrNull { it.id == shortcutId }?.extras?.let { extras ->
            ConversationKey.orNull(
                extras.getString(EXTRA_GATEWAY_CONFIG_ID),
                extras.getString(EXTRA_AGENT_ID),
                extras.getString(EXTRA_SESSION_ID)
            )
        }?.takeIf { it.shortcutId == shortcutId }
    }

    private fun recentCap(): Int {
        val max = runCatching { ShortcutManagerCompat.getMaxShortcutCountPerActivity(appContext) }.getOrDefault(4)
        return minOf(MAX_RECENT, (max - 1).coerceAtLeast(0))
    }

    private inline fun <T> guarded(fallback: T, block: () -> T): T = try {
        block()
    } catch (error: RuntimeException) {
        // IllegalStateException when rate limited or locked, IllegalArgumentException for limits.
        Log.w(TAG, "Shortcut update skipped: ${error.javaClass.simpleName}")
        fallback
    }

    companion object {
        const val SHARE_TARGET_CATEGORY = "com.universal.messenger.category.CONVERSATION_SHARE_TARGET"
        const val CAPABILITY_SEND_MESSAGE = "actions.intent.SEND_MESSAGE"
        const val CAPABILITY_RECEIVE_MESSAGE = "actions.intent.RECEIVE_MESSAGE"
        const val EXTRA_GATEWAY_CONFIG_ID = "gatewayConfigId"
        const val EXTRA_AGENT_ID = "agentId"
        const val EXTRA_SESSION_ID = "sessionId"
        const val MAX_RECENT = 3
        const val STALE_AFTER_MILLIS = 30L * 24 * 60 * 60 * 1_000
        private const val HERMES_AGENT_ID = "hermes"
        private const val TAG = "ConversationShortcuts"

        fun shortLabel(title: String, agentName: String): String = when {
            title.length <= 10 -> title
            agentName.isNotBlank() && agentName.length <= 10 -> agentName
            else -> title.take(9) + "…"
        }

        fun longLabel(title: String): String = if (title.length <= 25) title else title.take(24) + "…"
    }
}
