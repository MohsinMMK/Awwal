package com.universal.messenger.conversations

import android.content.Context
import com.universal.messenger.BuildConfig
import com.universal.messenger.db.ChatDao
import com.universal.messenger.db.ChatMessageEntity
import com.universal.messenger.prefs.GatewayCooldownSource
import com.universal.messenger.prefs.GatewayCooldownStore
import com.universal.messenger.updater.UpdatePreferences
import com.universal.messenger.work.AgentRetryWorker
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Outcome of a notification reply (T4-F1). */
sealed interface ReplyResult {
    data class Queued(val messageId: Int) : ReplyResult
    /** The active gateway is not the one the conversation belongs to; nothing was stored. */
    data object GatewayChanged : ReplyResult
    /** A required app update blocks new runs (mirrors `UpdateRunGate`). */
    data object BlockedByUpdate : ReplyResult
    /** Blank or longer than [ConversationReplySender.MAX_REPLY_LENGTH]. */
    data object Invalid : ReplyResult
    /** The conversation was deleted after the notification was posted. */
    data object ConversationUnavailable : ReplyResult
}

/**
 * Sends a notification reply through the app's validated retry path: the text is stored as a
 * `queued` USER row with a fresh `clientRequestId` (same format as `ChatViewModel.startAgentTask`)
 * and `AgentRetryWorker` delivers it with the same auth, URL policy, gateway-change guards and
 * T6 `Retry-After` cooldown gate as an in-app retry. No new network code.
 */
class ConversationReplySender(
    private val dao: ChatDao,
    private val resolver: ActiveGatewayResolver,
    private val blocksNewRuns: suspend () -> Boolean,
    private val cooldowns: GatewayCooldownSource?,
    private val enqueue: (messageId: Int, baseUrl: String, gatewayConfigId: String, initialDelayMillis: Long) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis
) {
    suspend fun send(key: ConversationKey, rawText: CharSequence?): ReplyResult {
        val text = rawText?.toString()?.trim().orEmpty()
        if (text.isEmpty() || text.length > MAX_REPLY_LENGTH) return ReplyResult.Invalid
        val active = resolver.current()
        if (active == null || active.configId != key.gatewayConfigId) return ReplyResult.GatewayChanged
        if (blocksNewRuns()) return ReplyResult.BlockedByUpdate
        dao.getSession(key.gatewayConfigId, key.agentId, key.sessionId)
            ?: return ReplyResult.ConversationUnavailable
        val now = clock()
        val messageId = dao.insertMessage(
            ChatMessageEntity(
                gatewayConfigId = key.gatewayConfigId,
                agentId = key.agentId,
                sessionId = key.sessionId,
                senderType = "USER",
                textContent = text,
                cardId = null,
                cardSchema = null,
                timestamp = now,
                deliveryStatus = "queued",
                clientRequestId = "${key.agentId}_${key.sessionId}_${UUID.randomUUID()}"
            )
        ).toInt()
        try {
            dao.updateSessionSummary(key.gatewayConfigId, key.agentId, key.sessionId, text, now)
            val cooldownMillis = cooldowns?.current(key.gatewayConfigId, now)?.remainingMillis(now) ?: 0L
            enqueue(messageId, active.normalizedBaseUrl, key.gatewayConfigId, cooldownMillis)
        } catch (error: Exception) {
            // Never leave a `queued` row that no worker will claim: mark it failed so the timeline
            // offers Retry, then let the receiver post its failure line. Best effort.
            withContext(NonCancellable) {
                runCatching { dao.updateMessageDeliveryStatus(messageId, key.gatewayConfigId, "failed", clock()) }
            }
            throw error
        }
        return ReplyResult.Queued(messageId)
    }

    companion object {
        /** Gateway normaliser `MAX_STRING_LENGTH` (gateway-orchestrator/lib/awwalFrameNormalizer.js). */
        const val MAX_REPLY_LENGTH = 8_000

        fun create(context: Context, dao: ChatDao, resolver: ActiveGatewayResolver): ConversationReplySender {
            val appContext = context.applicationContext
            return ConversationReplySender(
                dao = dao,
                resolver = resolver,
                blocksNewRuns = { UpdatePreferences(appContext).blocksNewRuns(BuildConfig.VERSION_CODE) },
                cooldowns = GatewayCooldownStore(appContext),
                enqueue = { messageId, baseUrl, configId, delay ->
                    AgentRetryWorker.enqueue(appContext, messageId, baseUrl, configId, initialDelayMillis = delay)
                }
            )
        }
    }
}
