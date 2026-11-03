package com.universal.messenger.conversations

import android.content.Context
import android.util.Log
import com.universal.messenger.db.ChatDao
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.prefs.AgentPreferencesStore
import com.universal.messenger.prefs.SystemSurfacePreferences
import com.universal.messenger.notifications.AwwalNotificationCenter
import com.universal.messenger.notifications.ConversationNotificationContent
import com.universal.messenger.notifications.ConversationNotificationKind
import com.universal.messenger.notifications.ConversationNotificationMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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
    },
    val shortcuts: ConversationShortcutPublisher = ConversationShortcutPublisher(context),
    private val widgetUpdater: WidgetUpdater = GlanceWidgetUpdater(context),
    showWidgetPreviews: () -> Flow<Boolean> = { SystemSurfacePreferences(context).showWidgetPreviews },
    /**
     * T5-F3 local aliases (agentId to display name) of one gateway. Every surface (notification
     * Person, shortcut labels and Person, widget rows) resolves the agent name through it, the same
     * way `ChatViewModel` does, so shortcuts and notifications never flip between alias and name.
     */
    private val agentAliases: (gatewayConfigId: String) -> Flow<Map<String, String>> = { configId ->
        AgentPreferencesStore(context).observe(configId).map { it.aliases }
    }
) : ConversationSurfaceEvents {
    /** T4-F3 widget data (read by `AwwalConversationsWidget.provideGlance`). */
    val widgetRepository: ConversationSurfaceRepository by lazy {
        ConversationSurfaceRepository(resolver, { dao }, showWidgetPreviews(), ::safeAliases)
    }

    private val syncStarted = AtomicBoolean(false)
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
            // Push RECEIVE usage first so the notification's setShortcutId resolves (T4-F2).
            shortcuts.pushUsage(key, agentName, conversationTitle, outgoing = false)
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
            shortcuts.pushUsage(key, agentName, conversationTitle, outgoing = false)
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
        launchSafely {
            shortcuts.pushUsage(key, agentName, conversationTitle, outgoing = true)
            refreshNow()
        }
    }

    override fun onConversationRead(key: ConversationKey) {
        launchSafely {
            notifications.cancelConversation(key)
            refreshNow()
        }
    }

    override fun onConversationOpened(key: ConversationKey) {
        launchSafely { shortcuts.reportUsed(key) }
    }

    override fun onConversationDeleted(key: ConversationKey) {
        launchSafely {
            notifications.cancelConversation(key)
            shortcuts.remove(key)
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

    /** One-shot refresh of the widget and the dynamic shortcut set for the active gateway. */
    internal suspend fun refreshNow() {
        if (widgetUpdater.hasWidgets()) widgetUpdater.updateAll()
        val active = resolver.current() ?: return
        shortcuts.publishRecent(
            active.configId,
            withAliases(dao.getInboxSummaries(active.configId).first(), safeAliases(active.configId).first())
        )
    }

    /**
     * Idempotent; called from `MainActivity.onCreate`. Re-publishes the recent shortcut set on
     * launch (dynamic shortcuts are not preserved across restore) and whenever the active
     * gateway's inbox changes, and refreshes placed widgets; both debounced by 1 s.
     */
    @OptIn(FlowPreview::class)
    fun ensureSyncStarted() {
        if (!syncStarted.compareAndSet(false, true)) return
        scope.launch {
            resolver.observe()
                .flatMapLatest { active ->
                    if (active == null) {
                        flowOf(null)
                    } else {
                        combine(dao.getInboxSummaries(active.configId), safeAliases(active.configId)) { summaries, aliases ->
                            active.configId to withAliases(summaries, aliases)
                        }
                    }
                }
                .debounce(SYNC_DEBOUNCE_MILLIS)
                .distinctUntilChanged()
                .catch { error -> Log.w(TAG, "Surface sync stopped: ${error.javaClass.simpleName}") }
                .collect { inbox -> inbox?.let { (configId, summaries) -> shortcuts.publishRecent(configId, summaries) } }
        }
        // T4-F3: refresh placed widgets within ~1 s of inbox, gateway or preview-setting changes.
        scope.launch {
            widgetSyncFlow(widgetRepository.widgetState(), widgetUpdater, SYNC_DEBOUNCE_MILLIS)
                .catch { error -> Log.w(TAG, "Widget sync stopped: ${error.javaClass.simpleName}") }
                .collect()
        }
    }

    /**
     * Agent display name (local alias first, then the Room name) and conversation title, for
     * background callers (worker, receiver); matches `ChatViewModel.surfaceAgentName`.
     */
    suspend fun labels(key: ConversationKey): Pair<String, String> {
        val alias = safeAliases(key.gatewayConfigId).first()[key.agentId]?.takeIf { it.isNotBlank() }
        val agentName = alias ?: runCatching {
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
        fallbackText: String? = null,
        silentUpdate: Boolean = false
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
                allowReply = allowReply,
                silentUpdate = silentUpdate
            )
        )
    }

    fun cancelConversation(key: ConversationKey) = notifications.cancelConversation(key)

    /** Aliases never block a surface: a read failure means "no aliases". */
    private fun safeAliases(gatewayConfigId: String): Flow<Map<String, String>> = try {
        agentAliases(gatewayConfigId).catch { emit(emptyMap()) }
    } catch (_: RuntimeException) {
        flowOf(emptyMap())
    }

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
        /** Replaces each summary's Room agent name with its non-blank local alias. */
        internal fun withAliases(summaries: List<AgentInboxSummary>, aliases: Map<String, String>): List<AgentInboxSummary> =
            if (aliases.isEmpty()) {
                summaries
            } else {
                summaries.map { summary ->
                    aliases[summary.agentId]?.takeIf { it.isNotBlank() }?.let { summary.copy(agentName = it) } ?: summary
                }
            }

        private const val TAG = "ConversationSurfaces"
        private const val RECENT_MESSAGES = 8
        internal const val SYNC_DEBOUNCE_MILLIS = 1_000L
    }
}
