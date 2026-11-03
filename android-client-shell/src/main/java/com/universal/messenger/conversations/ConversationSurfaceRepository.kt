package com.universal.messenger.conversations

import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.db.ChatDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

/** T4-F3 widget data contract. */
sealed interface WidgetState {
    data object Loading : WidgetState
    data object NotConnected : WidgetState
    data object Empty : WidgetState
    data object Error : WidgetState
    data class Content(val rows: List<WidgetRow>, val showPreviews: Boolean) : WidgetState
}

data class WidgetRow(
    val key: ConversationKey,
    val title: String,
    val agentName: String,
    val preview: String,
    val lastActivityAt: Long,
    val unreadCount: Int,
    val pinned: Boolean
)

/**
 * The widget's read-only view of Room (the app owns the data layer; the widget stays passive,
 * per the Glance guide). Re-keys on gateway change via `flatMapLatest`, so rows of an old gateway
 * disappear; any failure becomes [WidgetState.Error].
 */
class ConversationSurfaceRepository(
    private val resolver: ActiveGatewayResolver,
    private val daoProvider: () -> ChatDao,
    private val showPreviews: Flow<Boolean>,
    /** T5-F3 local aliases of one gateway (agentId to display name). */
    private val aliases: (gatewayConfigId: String) -> Flow<Map<String, String>> = { flowOf(emptyMap()) }
) {
    fun widgetState(): Flow<WidgetState> {
        val inbox: Flow<GatewayInbox?> = resolver.observe().flatMapLatest { active ->
            if (active == null) {
                flowOf(null)
            } else {
                val dao = daoProvider()
                combine(
                    dao.getAgents(active.configId),
                    dao.getInboxSummaries(active.configId),
                    aliases(active.configId)
                ) { agents, summaries, agentAliases ->
                    GatewayInbox(
                        active.configId,
                        hasAgents = agents.isNotEmpty(),
                        summaries = ConversationSurfaces.withAliases(summaries, agentAliases)
                    )
                }
            }
        }
        return combine(inbox, showPreviews) { gatewayInbox, previews ->
            if (gatewayInbox == null || !gatewayInbox.hasAgents) {
                WidgetState.NotConnected
            } else {
                val rows = toRows(gatewayInbox)
                if (rows.isEmpty()) WidgetState.Empty else WidgetState.Content(rows, previews)
            }
        }
            .catch { emit(WidgetState.Error) }
            .distinctUntilChanged()
    }

    private class GatewayInbox(val configId: String, val hasAgents: Boolean, val summaries: List<AgentInboxSummary>)

    private fun toRows(inbox: GatewayInbox): List<WidgetRow> = inbox.summaries
        .asSequence()
        .filter { !it.archived }
        .sortedWith(compareByDescending<AgentInboxSummary> { it.pinned }.thenByDescending { it.lastActivityAt })
        .mapNotNull { summary ->
            val key = ConversationKey.orNull(inbox.configId, summary.agentId, summary.sessionId)
                ?: return@mapNotNull null
            WidgetRow(
                key = key,
                title = summary.sessionTitle.ifBlank { summary.agentName },
                agentName = summary.agentName,
                preview = sanitizePreview(summary.previewText),
                lastActivityAt = summary.lastActivityAt,
                unreadCount = summary.unreadCount,
                pinned = summary.pinned
            )
        }
        .take(MAX_ROWS)
        .toList()

    companion object {
        /** RemoteViews collections stay small; the widget shows more rows when taller. */
        const val MAX_ROWS = 10
        const val MAX_PREVIEW_LENGTH = 120

        /**
         * First prose line of Markdown (code fences and their content skipped; falls back to the
         * first code line when the message is only code), capped at 120 characters.
         */
        fun sanitizePreview(text: String): String {
            var inFence = false
            var firstCodeLine: String? = null
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.startsWith("```")) {
                    inFence = !inFence
                    continue
                }
                if (line.isEmpty()) continue
                if (!inFence) return line.take(MAX_PREVIEW_LENGTH)
                if (firstCodeLine == null) firstCodeLine = line
            }
            return firstCodeLine.orEmpty().take(MAX_PREVIEW_LENGTH)
        }
    }
}
