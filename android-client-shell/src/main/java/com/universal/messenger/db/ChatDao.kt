package com.universal.messenger.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId ORDER BY timestamp ASC")
    fun getMessages(gatewayConfigId: String, agentId: String, sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM thoughts WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId ORDER BY timestamp ASC")
    fun getThoughts(gatewayConfigId: String, agentId: String, sessionId: String): Flow<List<ThoughtEntity>>

    @Query(
        """
        SELECT * FROM agent_runs
        WHERE gatewayConfigId = :gatewayConfigId
          AND agentId = :agentId
          AND sessionId = :sessionId
        ORDER BY startedAt DESC, updatedAt DESC
        LIMIT 1
        """
    )
    fun observeLatestAgentRun(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String
    ): Flow<AgentRunEntity?>

    @Query("SELECT * FROM agents WHERE gatewayConfigId = :gatewayConfigId")
    fun getAgents(gatewayConfigId: String): Flow<List<AgentEntity>>

    @Query("SELECT * FROM agent_sessions WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId ORDER BY lastActivityAt DESC, createdAt DESC")
    fun getSessionsForAgent(gatewayConfigId: String, agentId: String): Flow<List<AgentSessionEntity>>

    @Query("SELECT * FROM agent_sessions WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId LIMIT 1")
    suspend fun getSession(gatewayConfigId: String, agentId: String, sessionId: String): AgentSessionEntity?

    @Query(
        """
        SELECT
            a.agentId AS agentId,
            a.name AS agentName,
            a.description AS agentDescription,
            a.status AS agentStatus,
            s.sessionId AS sessionId,
            COALESCE(NULLIF(s.title, ''), a.name) AS sessionTitle,
            COALESCE((
                SELECT latest.textContent
                FROM chat_messages latest
                WHERE latest.gatewayConfigId = s.gatewayConfigId
                  AND latest.agentId = s.agentId
                  AND latest.sessionId = s.sessionId
                ORDER BY latest.timestamp DESC, latest.id DESC
                LIMIT 1
            ), s.summary, '') AS previewText,
            MAX(s.lastActivityAt, COALESCE((
                SELECT latest.timestamp
                FROM chat_messages latest
                WHERE latest.gatewayConfigId = s.gatewayConfigId
                  AND latest.agentId = s.agentId
                  AND latest.sessionId = s.sessionId
                ORDER BY latest.timestamp DESC, latest.id DESC
                LIMIT 1
            ), 0)) AS lastActivityAt,
            (
                SELECT COUNT(*)
                FROM chat_messages m
                WHERE m.gatewayConfigId = s.gatewayConfigId
                  AND m.agentId = s.agentId
                  AND m.sessionId = s.sessionId
                  AND m.senderType = 'AGENT'
                  AND m.timestamp > s.lastReadAt
            ) AS unreadCount,
            s.pinned AS pinned,
            s.archived AS archived,
            s.source AS source,
            s.isRemote AS isRemote,
            s.canDelete AS canDelete
        FROM agent_sessions s
        INNER JOIN agents a
            ON a.gatewayConfigId = s.gatewayConfigId
           AND a.agentId = s.agentId
        WHERE s.gatewayConfigId = :gatewayConfigId
        ORDER BY s.lastActivityAt DESC, s.createdAt DESC
        """
    )
    fun getInboxSummaries(gatewayConfigId: String): Flow<List<AgentInboxSummary>>

    /** T4-F1: monotonic read marker; returns the number of updated sessions (0 or 1). */
    @Query(
        "UPDATE agent_sessions SET lastReadAt = MAX(lastReadAt, :readAt) " +
            "WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId"
    )
    suspend fun markSessionRead(gatewayConfigId: String, agentId: String, sessionId: String, readAt: Long): Int

    /** T4-F1: newest user/agent text rows of one conversation (notification content). */
    @Query(
        """
        SELECT * FROM chat_messages
        WHERE gatewayConfigId = :gatewayConfigId
          AND agentId = :agentId
          AND sessionId = :sessionId
          AND senderType IN ('USER', 'AGENT')
          AND textContent IS NOT NULL
        ORDER BY timestamp DESC, id DESC
        LIMIT :limit
        """
    )
    suspend fun getRecentTextMessages(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        limit: Int
    ): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgent(agent: AgentEntity)

    /** One transaction, so observers see the discovered agents once instead of once per agent. */
    @Transaction
    suspend fun insertAgents(agents: List<AgentEntity>) {
        agents.forEach { insertAgent(it) }
    }

    /** Runs [block] atomically: one commit and one observer update for all of its writes. */
    @Transaction
    suspend fun inTransaction(block: suspend () -> Unit) {
        block()
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRemoteMessages(messages: List<ChatMessageEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAgentRun(run: AgentRunEntity)

    @Query("SELECT * FROM agent_runs WHERE messageId = :messageId AND gatewayConfigId = :gatewayConfigId LIMIT 1")
    suspend fun getAgentRunForMessage(messageId: Int, gatewayConfigId: String): AgentRunEntity?

    @Query(
        """
        SELECT agent_runs.* FROM agent_runs
        INNER JOIN chat_messages ON chat_messages.id = agent_runs.messageId
        WHERE agent_runs.gatewayConfigId = :gatewayConfigId
          AND agent_runs.runId IS NOT NULL
          AND agent_runs.phase IN ('RUNNING', 'WAITING_APPROVAL', 'RECONNECTING')
          AND chat_messages.deliveryStatus = 'accepted'
        ORDER BY agent_runs.updatedAt ASC
        """
    )
    suspend fun getRecoverableAgentRuns(gatewayConfigId: String): List<AgentRunEntity>

    @Query(
        """
        UPDATE agent_runs SET runId = NULL, phase = 'SUBMITTING', startedAt = :timestamp, updatedAt = :timestamp,
            completedAt = NULL, currentActivity = 'Submitting to agent', activityStepsJson = '[]',
            partialResponse = '', terminalError = NULL
        WHERE localRunId = :localRunId AND phase IN ('FAILED', 'SUBMITTING')
        """
    )
    suspend fun restartAgentRun(localRunId: String, timestamp: Long): Int

    @Query(
        """
        UPDATE agent_runs SET
            runId = COALESCE(:runId, runId),
            phase = :phase,
            currentActivity = :currentActivity,
            activityStepsJson = :activityStepsJson,
            partialResponse = :partialResponse,
            terminalError = :terminalError,
            updatedAt = :updatedAt
        WHERE localRunId = :localRunId
          AND phase NOT IN ('COMPLETED', 'FAILED', 'STOPPED')
        """
    )
    suspend fun updateAgentRunProgress(
        localRunId: String,
        runId: String?,
        phase: String,
        currentActivity: String?,
        activityStepsJson: String,
        partialResponse: String,
        terminalError: String?,
        updatedAt: Long
    ): Int

    @Query(
        """
        UPDATE agent_runs SET
            phase = :phase,
            currentActivity = :currentActivity,
            terminalError = NULL,
            updatedAt = :updatedAt
        WHERE localRunId = :localRunId
          AND phase NOT IN ('COMPLETED', 'FAILED', 'STOPPED')
        """
    )
    suspend fun updateAgentRunPhase(
        localRunId: String,
        phase: String,
        currentActivity: String,
        updatedAt: Long
    ): Int

    @Query(
        """
        UPDATE agent_runs SET
            phase = :phase,
            partialResponse = :partialResponse,
            terminalError = :terminalError,
            updatedAt = :timestamp,
            completedAt = :timestamp
        WHERE localRunId = :localRunId
          AND phase NOT IN ('COMPLETED', 'FAILED', 'STOPPED')
        """
    )
    suspend fun markAgentRunTerminal(
        localRunId: String,
        phase: String,
        partialResponse: String,
        terminalError: String?,
        timestamp: Long
    ): Int

    @Query("SELECT * FROM chat_messages WHERE id = :messageId AND gatewayConfigId = :gatewayConfigId LIMIT 1")
    suspend fun getMessageById(messageId: Int, gatewayConfigId: String): ChatMessageEntity?

    @Query(
        "SELECT * FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId AND clientRequestId = :clientRequestId LIMIT 1"
    )
    suspend fun getMessageByClientRequestId(
        gatewayConfigId: String,
        clientRequestId: String
    ): ChatMessageEntity?

    @Query(
        "SELECT * FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId " +
            "AND sessionId = :sessionId AND remoteMessageId = :remoteMessageId LIMIT 1"
    )
    suspend fun getMessageByRemoteId(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        remoteMessageId: String
    ): ChatMessageEntity?

    @Query(
        "SELECT * FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId " +
            "AND sessionId = :sessionId AND senderType = :senderType AND textContent = :textContent " +
            "AND remoteMessageId IS NULL ORDER BY timestamp ASC, id ASC LIMIT 1"
    )
    suspend fun findUnlinkedMatchingMessage(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        senderType: String,
        textContent: String
    ): ChatMessageEntity?

    @Query("UPDATE chat_messages SET remoteMessageId = :remoteMessageId WHERE id = :messageId AND remoteMessageId IS NULL")
    suspend fun linkRemoteMessageId(messageId: Int, remoteMessageId: String): Int

    @Query("DELETE FROM chat_messages WHERE id = :messageId AND gatewayConfigId = :gatewayConfigId")
    suspend fun deleteMessage(messageId: Int, gatewayConfigId: String)

    @Query("SELECT * FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId AND senderType = 'USER' AND deliveryStatus IN ('failed', 'queued') ORDER BY timestamp ASC")
    suspend fun getRetryableUserMessages(gatewayConfigId: String): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId AND senderType = 'USER' AND deliveryStatus IN ('sending', 'accepted', 'failed', 'queued') ORDER BY timestamp ASC")
    suspend fun getPendingUserMessages(gatewayConfigId: String): List<ChatMessageEntity>

    @Query(
        """
        UPDATE chat_messages
        SET deliveryStatus = :status,
            retryCount = retryCount + :retryIncrement,
            deliveryUpdatedAt = :timestamp
        WHERE id = :messageId AND gatewayConfigId = :gatewayConfigId
        """
    )
    suspend fun updateMessageDeliveryStatus(
        messageId: Int,
        gatewayConfigId: String,
        status: String,
        timestamp: Long,
        retryIncrement: Int = 0
    ): Int

    @Query(
        """
        UPDATE chat_messages
        SET deliveryStatus = 'sending', deliveryUpdatedAt = :timestamp
        WHERE id = :messageId
          AND gatewayConfigId = :gatewayConfigId
          AND senderType = 'USER'
          AND (
              deliveryStatus IN ('failed', 'queued')
              OR (deliveryStatus = 'sending' AND deliveryUpdatedAt <= :staleBefore)
          )
        """
    )
    suspend fun claimMessageForRetry(
        messageId: Int,
        gatewayConfigId: String,
        timestamp: Long,
        staleBefore: Long = timestamp
    ): Int

    @Query(
        """
        UPDATE chat_messages
        SET deliveryStatus = 'queued',
            retryCount = retryCount + 1,
            deliveryUpdatedAt = :timestamp
        WHERE id = :messageId
          AND gatewayConfigId = :gatewayConfigId
          AND deliveryStatus = 'sending'
          AND deliveryUpdatedAt = :claimedAt
        """
    )
    suspend fun requeueMessageAfterFailure(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        timestamp: Long
    ): Int

    @Query(
        """
        UPDATE chat_messages
        SET deliveryStatus = 'queued', deliveryUpdatedAt = :timestamp
        WHERE id = :messageId
          AND gatewayConfigId = :gatewayConfigId
          AND deliveryStatus = 'sending'
          AND deliveryUpdatedAt = :claimedAt
        """
    )
    suspend fun releaseRetryClaim(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        timestamp: Long
    ): Int

    @Query(
        """
        SELECT id FROM chat_messages
        WHERE gatewayConfigId = :gatewayConfigId
          AND agentId = :agentId
          AND sessionId = :sessionId
          AND senderType = 'USER'
          AND deliveryStatus IN ('sending', 'accepted', 'queued', 'failed')
        """
    )
    suspend fun getPendingMessageIdsForSession(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String
    ): List<Int>

    @Query(
        """
        SELECT id FROM chat_messages
        WHERE gatewayConfigId = :gatewayConfigId
          AND agentId = :agentId
          AND senderType = 'USER'
          AND deliveryStatus IN ('sending', 'accepted', 'queued', 'failed')
        """
    )
    suspend fun getPendingMessageIdsForAgent(
        gatewayConfigId: String,
        agentId: String
    ): List<Int>

    @Query(
        """
        UPDATE chat_messages
        SET deliveryStatus = 'gateway_changed'
        WHERE id = :messageId
          AND gatewayConfigId = :gatewayConfigId
          AND senderType = 'USER'
          AND deliveryStatus IN ('sending', 'accepted', 'queued', 'failed')
        """
    )
    suspend fun markMessageGatewayChanged(messageId: Int, gatewayConfigId: String): Int

    @Query(
        """
        UPDATE chat_messages
        SET deliveryStatus = 'gateway_changed', deliveryUpdatedAt = :timestamp
        WHERE id = :messageId
          AND gatewayConfigId = :gatewayConfigId
          AND senderType = 'USER'
          AND deliveryStatus IN ('sending', 'accepted')
          AND deliveryUpdatedAt = :claimedAt
        """
    )
    suspend fun markClaimGatewayChanged(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        timestamp: Long
    ): Int

    @Query(
        "SELECT EXISTS(SELECT 1 FROM chat_messages WHERE id = :messageId AND gatewayConfigId = :gatewayConfigId AND deliveryStatus = 'sending')"
    )
    suspend fun isMessageSending(messageId: Int, gatewayConfigId: String): Boolean

    @Query(
        "SELECT EXISTS(SELECT 1 FROM chat_messages WHERE id = :messageId AND gatewayConfigId = :gatewayConfigId AND deliveryStatus IN ('sending', 'accepted') AND deliveryUpdatedAt = :claimedAt)"
    )
    suspend fun isMessageClaimActive(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long
    ): Boolean

    @Query(
        "UPDATE chat_messages SET deliveryUpdatedAt = :renewedAt WHERE id = :messageId AND gatewayConfigId = :gatewayConfigId AND deliveryStatus IN ('sending', 'accepted') AND deliveryUpdatedAt = :claimedAt"
    )
    suspend fun renewMessageClaim(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        renewedAt: Long
    ): Int

    @Query(
        "UPDATE chat_messages SET deliveryStatus = 'sent', deliveryUpdatedAt = :timestamp WHERE id = :messageId AND gatewayConfigId = :gatewayConfigId AND deliveryStatus IN ('sending', 'accepted') AND deliveryUpdatedAt = :claimedAt"
    )
    suspend fun markMessageSent(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        timestamp: Long
    ): Int

    @Query(
        "UPDATE chat_messages SET deliveryStatus = 'accepted', deliveryUpdatedAt = :acceptedAt WHERE id = :messageId AND gatewayConfigId = :gatewayConfigId AND deliveryStatus = 'sending' AND deliveryUpdatedAt = :claimedAt"
    )
    suspend fun markMessageAccepted(
        messageId: Int,
        gatewayConfigId: String,
        claimedAt: Long,
        acceptedAt: Long
    ): Int

    @Query(
        """
        UPDATE chat_messages
        SET deliveryStatus = 'gateway_changed'
        WHERE gatewayConfigId = :gatewayConfigId
          AND senderType = 'USER'
          AND deliveryStatus IN ('sending', 'accepted', 'queued', 'failed')
        """
    )
    suspend fun blockPendingMessagesForGatewayChange(gatewayConfigId: String)

    @Query(
        """
        UPDATE chat_messages
        SET deliveryStatus = 'queued', deliveryUpdatedAt = :timestamp
        WHERE gatewayConfigId = :gatewayConfigId
          AND senderType = 'USER'
          AND deliveryStatus = 'sending'
        """
    )
    suspend fun releaseAllSendingClaims(gatewayConfigId: String, timestamp: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertThought(thought: ThoughtEntity)

    @Upsert
    suspend fun upsertSession(session: AgentSessionEntity)

    @Query(
        """
        UPDATE agent_sessions
        SET summary = :summary,
            lastActivityAt = :lastActivityAt
        WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId
        """
    )
    suspend fun updateSessionSummary(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        summary: String,
        lastActivityAt: Long
    )

    @Query(
        "UPDATE agent_sessions SET remoteSyncedAt = :remoteSyncedAt, messageCount = MAX(messageCount, :messageCount) " +
            "WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId"
    )
    suspend fun markSessionRemoteSynced(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        remoteSyncedAt: Long,
        messageCount: Int
    )

    @Query("DELETE FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId")
    suspend fun clearMessagesForSession(gatewayConfigId: String, agentId: String, sessionId: String)

    @Query("DELETE FROM thoughts WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId")
    suspend fun clearThoughtsForSession(gatewayConfigId: String, agentId: String, sessionId: String)

    @Query("DELETE FROM agent_sessions WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId")
    suspend fun deleteSession(gatewayConfigId: String, agentId: String, sessionId: String)

    @Transaction
    suspend fun deleteSessionData(gatewayConfigId: String, agentId: String, sessionId: String) {
        clearMessagesForSession(gatewayConfigId, agentId, sessionId)
        clearThoughtsForSession(gatewayConfigId, agentId, sessionId)
        deleteSession(gatewayConfigId, agentId, sessionId)
    }

    /**
     * T3-F2: edit a failed/queued user row in place. `newClientRequestId` must be fresh when the text
     * changed (a retained gateway run is bound to its original payload); unchanged text keeps the old id.
     */
    @Query(
        "UPDATE chat_messages SET textContent = :text, clientRequestId = :newClientRequestId, deliveryUpdatedAt = :now " +
            "WHERE id = :messageId AND gatewayConfigId = :gatewayConfigId AND senderType = 'USER' " +
            "AND deliveryStatus IN ('failed','queued')"
    )
    suspend fun updateUndeliveredMessageText(
        messageId: Int,
        gatewayConfigId: String,
        text: String,
        newClientRequestId: String,
        now: Long
    ): Int

    /** T3-F2: removes the rewound turn; ordering matches `getMessages … ORDER BY timestamp` with an id tiebreak. */
    @Query(
        "DELETE FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId " +
            "AND sessionId = :sessionId AND (timestamp > :fromTs OR (timestamp = :fromTs AND id >= :fromId))"
    )
    suspend fun deleteMessagesFrom(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        fromTs: Long,
        fromId: Int
    ): Int

    @Query(
        "DELETE FROM thoughts WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId " +
            "AND sessionId = :sessionId AND timestamp >= :fromTs"
    )
    suspend fun deleteThoughtsFrom(gatewayConfigId: String, agentId: String, sessionId: String, fromTs: Long): Int

    @Query(
        "DELETE FROM agent_runs WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId " +
            "AND sessionId = :sessionId AND startedAt >= :fromTs"
    )
    suspend fun deleteAgentRunsFrom(gatewayConfigId: String, agentId: String, sessionId: String, fromTs: Long): Int

    @Transaction
    suspend fun truncateConversationFrom(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        fromTs: Long,
        fromId: Int
    ) {
        deleteAgentRunsFrom(gatewayConfigId, agentId, sessionId, fromTs)
        deleteThoughtsFrom(gatewayConfigId, agentId, sessionId, fromTs)
        deleteMessagesFrom(gatewayConfigId, agentId, sessionId, fromTs, fromId)
    }

    /** T3-F2: local rows linked to Hermes message ids, for authoritative history pruning. */
    @Query(
        "SELECT id, remoteMessageId FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId " +
            "AND agentId = :agentId AND sessionId = :sessionId AND remoteMessageId IS NOT NULL"
    )
    suspend fun getLinkedRemoteIds(gatewayConfigId: String, agentId: String, sessionId: String): List<LinkedRemoteId>

    @Query("DELETE FROM chat_messages WHERE id IN (:ids) AND gatewayConfigId = :gatewayConfigId")
    suspend fun deleteMessagesByIds(gatewayConfigId: String, ids: List<Int>): Int

    @Query("UPDATE agent_sessions SET title = :title WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId")
    suspend fun renameSession(gatewayConfigId: String, agentId: String, sessionId: String, title: String)

    @Query("UPDATE agent_sessions SET pinned = :pinned WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId")
    suspend fun setSessionPinned(gatewayConfigId: String, agentId: String, sessionId: String, pinned: Boolean)

    @Query("UPDATE agent_sessions SET archived = :archived WHERE gatewayConfigId = :gatewayConfigId AND agentId = :agentId AND sessionId = :sessionId")
    suspend fun setSessionArchived(gatewayConfigId: String, agentId: String, sessionId: String, archived: Boolean)

    @Query("DELETE FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId")
    suspend fun clearMessages(gatewayConfigId: String)

    @Query("DELETE FROM thoughts WHERE gatewayConfigId = :gatewayConfigId")
    suspend fun clearThoughts(gatewayConfigId: String)

    @Query(
        """
        SELECT agentId FROM agents
        WHERE gatewayConfigId = :gatewayConfigId
          AND (endpoint LIKE '%/api/mock-agents/%'
           OR endpoint LIKE 'http://10.0.2.2:%'
           OR endpoint LIKE 'http://localhost:%'
           OR endpoint LIKE 'http://127.0.0.1:%')
        """
    )
    suspend fun getDevMockAgentIds(gatewayConfigId: String): List<String>

    @Query("DELETE FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId AND agentId IN (:agentIds)")
    suspend fun deleteMessagesForAgents(gatewayConfigId: String, agentIds: List<String>)

    @Query("DELETE FROM thoughts WHERE gatewayConfigId = :gatewayConfigId AND agentId IN (:agentIds)")
    suspend fun deleteThoughtsForAgents(gatewayConfigId: String, agentIds: List<String>)

    @Query("DELETE FROM agent_sessions WHERE gatewayConfigId = :gatewayConfigId AND agentId IN (:agentIds)")
    suspend fun deleteSessionsForAgents(gatewayConfigId: String, agentIds: List<String>)

    @Query("DELETE FROM agents WHERE gatewayConfigId = :gatewayConfigId AND agentId IN (:agentIds)")
    suspend fun deleteAgentsByIds(gatewayConfigId: String, agentIds: List<String>)

    @Query("UPDATE chat_messages SET gatewayConfigId = :gatewayConfigId WHERE gatewayConfigId = '__legacy_gateway_v7__'")
    suspend fun adoptLegacyMessages(gatewayConfigId: String)

    @Query("UPDATE thoughts SET gatewayConfigId = :gatewayConfigId WHERE gatewayConfigId = '__legacy_gateway_v7__'")
    suspend fun adoptLegacyThoughts(gatewayConfigId: String)

    @Query("UPDATE agent_sessions SET gatewayConfigId = :gatewayConfigId WHERE gatewayConfigId = '__legacy_gateway_v7__'")
    suspend fun adoptLegacySessions(gatewayConfigId: String)

    @Query("UPDATE agents SET gatewayConfigId = :gatewayConfigId WHERE gatewayConfigId = '__legacy_gateway_v7__'")
    suspend fun adoptLegacyAgents(gatewayConfigId: String)
    @Query("UPDATE agent_runs SET gatewayConfigId = :gatewayConfigId WHERE gatewayConfigId = '__legacy_gateway_v7__'")
    suspend fun adoptLegacyAgentRuns(gatewayConfigId: String)

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM chat_messages WHERE gatewayConfigId = '__legacy_gateway_v7__') +
            (SELECT COUNT(*) FROM thoughts WHERE gatewayConfigId = '__legacy_gateway_v7__') +
            (SELECT COUNT(*) FROM agent_sessions WHERE gatewayConfigId = '__legacy_gateway_v7__') +
            (SELECT COUNT(*) FROM agents WHERE gatewayConfigId = '__legacy_gateway_v7__') +
            (SELECT COUNT(*) FROM agent_runs WHERE gatewayConfigId = '__legacy_gateway_v7__')
        """
    )
    suspend fun countLegacyGatewayRows(): Int

    @Query(
        """
        SELECT
            (SELECT COUNT(*) FROM chat_messages WHERE gatewayConfigId = :gatewayConfigId) +
            (SELECT COUNT(*) FROM thoughts WHERE gatewayConfigId = :gatewayConfigId) +
            (SELECT COUNT(*) FROM agent_sessions WHERE gatewayConfigId = :gatewayConfigId) +
            (SELECT COUNT(*) FROM agents WHERE gatewayConfigId = :gatewayConfigId) +
            (SELECT COUNT(*) FROM agent_runs WHERE gatewayConfigId = :gatewayConfigId)
        """
    )
    suspend fun countGatewayRows(gatewayConfigId: String): Int

    @Query("UPDATE chat_messages SET gatewayConfigId = :newId WHERE gatewayConfigId = :oldId")
    suspend fun rekeyMessages(oldId: String, newId: String)

    @Query("UPDATE thoughts SET gatewayConfigId = :newId WHERE gatewayConfigId = :oldId")
    suspend fun rekeyThoughts(oldId: String, newId: String)

    @Query("UPDATE agent_sessions SET gatewayConfigId = :newId WHERE gatewayConfigId = :oldId")
    suspend fun rekeySessions(oldId: String, newId: String)

    @Query("UPDATE agents SET gatewayConfigId = :newId WHERE gatewayConfigId = :oldId")
    suspend fun rekeyAgents(oldId: String, newId: String)
    @Query("UPDATE agent_runs SET gatewayConfigId = :newId WHERE gatewayConfigId = :oldId")
    suspend fun rekeyAgentRuns(oldId: String, newId: String)

    @Transaction
    suspend fun rekeyGatewayData(oldId: String, newId: String): Boolean {
        if (oldId == newId || countGatewayRows(oldId) == 0) return false
        require(oldId.matches(Regex("[a-f0-9]{64}")) && newId.matches(Regex("[a-f0-9]{64}")))
        check(countGatewayRows(newId) == 0) {
            "Existing and migrated gateway data cannot be merged automatically."
        }
        rekeyMessages(oldId, newId)
        rekeyThoughts(oldId, newId)
        rekeySessions(oldId, newId)
        rekeyAgents(oldId, newId)
        rekeyAgentRuns(oldId, newId)
        return true
    }

    @Transaction
    suspend fun deleteAgentData(gatewayConfigId: String, agentId: String) {
        val agentIds = listOf(agentId)
        deleteMessagesForAgents(gatewayConfigId, agentIds)
        deleteThoughtsForAgents(gatewayConfigId, agentIds)
        deleteSessionsForAgents(gatewayConfigId, agentIds)
        deleteAgentsByIds(gatewayConfigId, agentIds)
    }

    @Transaction
    suspend fun deleteDevMockAgents(gatewayConfigId: String) {
        val agentIds = getDevMockAgentIds(gatewayConfigId)
        if (agentIds.isEmpty()) return
        deleteMessagesForAgents(gatewayConfigId, agentIds)
        deleteThoughtsForAgents(gatewayConfigId, agentIds)
        deleteSessionsForAgents(gatewayConfigId, agentIds)
        deleteAgentsByIds(gatewayConfigId, agentIds)
    }

    @Transaction
    suspend fun adoptLegacyData(gatewayConfigId: String): Boolean {
        if (countLegacyGatewayRows() == 0) return false
        require(gatewayConfigId.matches(Regex("[a-f0-9]{64}"))) {
            "Gateway configuration id must be a SHA-256 hex digest."
        }
        check(countGatewayRows(gatewayConfigId) == 0) {
            "Legacy and scoped gateway data cannot be merged automatically."
        }
        adoptLegacyMessages(gatewayConfigId)
        adoptLegacyThoughts(gatewayConfigId)
        adoptLegacySessions(gatewayConfigId)
        adoptLegacyAgents(gatewayConfigId)
        adoptLegacyAgentRuns(gatewayConfigId)
        return true
    }

    @Transaction
    suspend fun completeMessageWithResponse(
        gatewayConfigId: String,
        messageId: Int,
        deliveryClaimUpdatedAt: Long,
        response: ChatMessageEntity?,
        agentId: String,
        sessionId: String,
        summary: String,
        timestamp: Long,
        localRunId: String? = null,
        terminalPhase: String = "COMPLETED"
    ): Boolean {
        require(terminalPhase in setOf("COMPLETED", "STOPPED"))
        if (!isMessageClaimActive(messageId, gatewayConfigId, deliveryClaimUpdatedAt)) return false
        response?.let {
            require(
                it.gatewayConfigId == gatewayConfigId &&
                    it.agentId == agentId &&
                    it.sessionId == sessionId
            ) { "Response identity does not match its delivery claim." }
        }
        if (localRunId != null && markAgentRunTerminal(
                localRunId = localRunId,
                phase = terminalPhase,
                partialResponse = response?.textContent.orEmpty(),
                terminalError = null,
                timestamp = timestamp
            ) != 1
        ) return false
        check(markMessageSent(messageId, gatewayConfigId, deliveryClaimUpdatedAt, timestamp) == 1)
        response?.let { insertMessage(it) }
        if (summary.isNotBlank()) {
            updateSessionSummary(gatewayConfigId, agentId, sessionId, summary, timestamp)
        }
        return true
    }

    @Transaction
    suspend fun acceptAgentRun(
        localRunId: String,
        upstreamRunId: String,
        messageId: Int,
        gatewayConfigId: String,
        deliveryClaimUpdatedAt: Long,
        acceptedAt: Long,
        currentActivity: String,
        activityStepsJson: String,
        partialResponse: String
    ): Boolean {
        if (!isMessageClaimActive(messageId, gatewayConfigId, deliveryClaimUpdatedAt)) return false
        if (updateAgentRunProgress(
                localRunId = localRunId,
                runId = upstreamRunId,
                phase = "RUNNING",
                currentActivity = currentActivity,
                activityStepsJson = activityStepsJson,
                partialResponse = partialResponse,
                terminalError = null,
                updatedAt = acceptedAt
            ) != 1
        ) return false
        check(markMessageAccepted(messageId, gatewayConfigId, deliveryClaimUpdatedAt, acceptedAt) == 1)
        return true
    }

    @Transaction
    suspend fun finishAgentRunWithoutResponse(
        localRunId: String,
        gatewayConfigId: String,
        messageId: Int,
        deliveryClaimUpdatedAt: Long,
        terminalPhase: String,
        partialResponse: String,
        terminalError: String?,
        timestamp: Long
    ): Boolean {
        require(terminalPhase in setOf("FAILED", "STOPPED"))
        if (!isMessageClaimActive(messageId, gatewayConfigId, deliveryClaimUpdatedAt)) return false
        if (markAgentRunTerminal(
                localRunId = localRunId,
                phase = terminalPhase,
                partialResponse = partialResponse,
                terminalError = terminalError,
                timestamp = timestamp
            ) != 1
        ) return false
        check(markMessageSent(messageId, gatewayConfigId, deliveryClaimUpdatedAt, timestamp) == 1)
        return true
    }

    @Transaction
    suspend fun failAgentRunAndRequeue(
        localRunId: String,
        gatewayConfigId: String,
        messageId: Int,
        deliveryClaimUpdatedAt: Long,
        partialResponse: String,
        terminalError: String?,
        timestamp: Long
    ): Boolean {
        if (!isMessageClaimActive(messageId, gatewayConfigId, deliveryClaimUpdatedAt)) return false
        if (markAgentRunTerminal(
                localRunId = localRunId,
                phase = "FAILED",
                partialResponse = partialResponse,
                terminalError = terminalError,
                timestamp = timestamp
            ) != 1
        ) return false
        check(requeueMessageAfterFailure(messageId, gatewayConfigId, deliveryClaimUpdatedAt, timestamp) == 1)
        return true
    }
}

/** T3-F2 projection of a local row and its Hermes message id. */
data class LinkedRemoteId(val id: Int, val remoteMessageId: String)
