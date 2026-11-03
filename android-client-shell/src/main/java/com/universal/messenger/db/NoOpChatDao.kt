package com.universal.messenger.db

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * No-op [ChatDao] implementation used when persistence is unavailable (dev mock
 * mode without a Room database). All reads emit empty lists; all writes are no-ops.
 * This eliminates `chatDao != null` dual code paths in the ViewModel.
 */
object NoOpChatDao : ChatDao {
    private val emptyMessages: Flow<List<ChatMessageEntity>> = flowOf(emptyList())
    private val emptyThoughts: Flow<List<ThoughtEntity>> = flowOf(emptyList())
    private val emptyAgentRun: Flow<AgentRunEntity?> = flowOf(null)
    private val emptyAgents: Flow<List<AgentEntity>> = flowOf(emptyList())
    private val emptySessions: Flow<List<AgentSessionEntity>> = flowOf(emptyList())
    private val emptyInbox: Flow<List<AgentInboxSummary>> = flowOf(emptyList())

    override fun getMessages(gatewayConfigId: String, agentId: String, sessionId: String): Flow<List<ChatMessageEntity>> = emptyMessages
    override fun getThoughts(gatewayConfigId: String, agentId: String, sessionId: String): Flow<List<ThoughtEntity>> = emptyThoughts
    override fun observeLatestAgentRun(gatewayConfigId: String, agentId: String, sessionId: String): Flow<AgentRunEntity?> = emptyAgentRun
    override fun getAgents(gatewayConfigId: String): Flow<List<AgentEntity>> = emptyAgents
    override fun getSessionsForAgent(gatewayConfigId: String, agentId: String): Flow<List<AgentSessionEntity>> = emptySessions
    override suspend fun getSession(gatewayConfigId: String, agentId: String, sessionId: String): AgentSessionEntity? = null
    override fun getInboxSummaries(gatewayConfigId: String): Flow<List<AgentInboxSummary>> = emptyInbox

    override suspend fun markSessionRead(gatewayConfigId: String, agentId: String, sessionId: String, readAt: Long): Int = 0
    override suspend fun getRecentTextMessages(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        limit: Int
    ): List<ChatMessageEntity> = emptyList()
    override suspend fun insertAgent(agent: AgentEntity) {}
    override suspend fun insertMessage(message: ChatMessageEntity): Long = 0L
    override suspend fun insertRemoteMessages(messages: List<ChatMessageEntity>): List<Long> = emptyList()
    override suspend fun insertAgentRun(run: AgentRunEntity) {}
    override suspend fun getAgentRunForMessage(messageId: Int, gatewayConfigId: String): AgentRunEntity? = null
    override suspend fun getRecoverableAgentRuns(gatewayConfigId: String): List<AgentRunEntity> = emptyList()
    override suspend fun restartAgentRun(localRunId: String, timestamp: Long): Int = 0
    override suspend fun updateAgentRunProgress(localRunId: String, runId: String?, phase: String, currentActivity: String?, activityStepsJson: String, partialResponse: String, terminalError: String?, updatedAt: Long): Int = 0
    override suspend fun updateAgentRunPhase(localRunId: String, phase: String, currentActivity: String, updatedAt: Long): Int = 0
    override suspend fun markAgentRunTerminal(localRunId: String, phase: String, partialResponse: String, terminalError: String?, timestamp: Long): Int = 0
    override suspend fun getMessageById(messageId: Int, gatewayConfigId: String): ChatMessageEntity? = null
    override suspend fun getMessageByClientRequestId(gatewayConfigId: String, clientRequestId: String): ChatMessageEntity? = null
    override suspend fun getMessageByRemoteId(gatewayConfigId: String, agentId: String, sessionId: String, remoteMessageId: String): ChatMessageEntity? = null
    override suspend fun findUnlinkedMatchingMessage(gatewayConfigId: String, agentId: String, sessionId: String, senderType: String, textContent: String): ChatMessageEntity? = null
    override suspend fun linkRemoteMessageId(messageId: Int, remoteMessageId: String): Int = 0
    override suspend fun deleteMessage(messageId: Int, gatewayConfigId: String) {}
    override suspend fun getRetryableUserMessages(gatewayConfigId: String): List<ChatMessageEntity> = emptyList()
    override suspend fun getPendingUserMessages(gatewayConfigId: String): List<ChatMessageEntity> = emptyList()
    override suspend fun updateMessageDeliveryStatus(
        messageId: Int,
        gatewayConfigId: String,
        status: String,
        timestamp: Long,
        retryIncrement: Int
    ): Int = 0
    override suspend fun claimMessageForRetry(messageId: Int, gatewayConfigId: String, timestamp: Long, staleBefore: Long): Int = 0
    override suspend fun requeueMessageAfterFailure(messageId: Int, gatewayConfigId: String, claimedAt: Long, timestamp: Long): Int = 0
    override suspend fun releaseRetryClaim(messageId: Int, gatewayConfigId: String, claimedAt: Long, timestamp: Long): Int = 0
    override suspend fun getPendingMessageIdsForSession(gatewayConfigId: String, agentId: String, sessionId: String): List<Int> = emptyList()
    override suspend fun getPendingMessageIdsForAgent(gatewayConfigId: String, agentId: String): List<Int> = emptyList()
    override suspend fun markMessageGatewayChanged(messageId: Int, gatewayConfigId: String): Int = 0
    override suspend fun markClaimGatewayChanged(messageId: Int, gatewayConfigId: String, claimedAt: Long, timestamp: Long): Int = 0
    override suspend fun isMessageSending(messageId: Int, gatewayConfigId: String): Boolean = false
    override suspend fun isMessageClaimActive(messageId: Int, gatewayConfigId: String, claimedAt: Long): Boolean = false
    override suspend fun renewMessageClaim(messageId: Int, gatewayConfigId: String, claimedAt: Long, renewedAt: Long): Int = 0
    override suspend fun markMessageSent(messageId: Int, gatewayConfigId: String, claimedAt: Long, timestamp: Long): Int = 0
    override suspend fun markMessageAccepted(messageId: Int, gatewayConfigId: String, claimedAt: Long, acceptedAt: Long): Int = 0
    override suspend fun blockPendingMessagesForGatewayChange(gatewayConfigId: String) {}
    override suspend fun releaseAllSendingClaims(gatewayConfigId: String, timestamp: Long): Int = 0

    override suspend fun insertThought(thought: ThoughtEntity) {}
    override suspend fun upsertSession(session: AgentSessionEntity) {}
    override suspend fun updateSessionSummary(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        summary: String,
        lastActivityAt: Long
    ) {}
    override suspend fun markSessionRemoteSynced(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        remoteSyncedAt: Long,
        messageCount: Int
    ) {}

    override suspend fun clearMessagesForSession(gatewayConfigId: String, agentId: String, sessionId: String) {}
    override suspend fun clearThoughtsForSession(gatewayConfigId: String, agentId: String, sessionId: String) {}
    override suspend fun deleteSession(gatewayConfigId: String, agentId: String, sessionId: String) {}
    override suspend fun renameSession(gatewayConfigId: String, agentId: String, sessionId: String, title: String) {}
    override suspend fun setSessionPinned(gatewayConfigId: String, agentId: String, sessionId: String, pinned: Boolean) {}
    override suspend fun setSessionArchived(gatewayConfigId: String, agentId: String, sessionId: String, archived: Boolean) {}
    override suspend fun clearMessages(gatewayConfigId: String) {}
    override suspend fun clearThoughts(gatewayConfigId: String) {}

    override suspend fun getDevMockAgentIds(gatewayConfigId: String): List<String> = emptyList()
    override suspend fun deleteMessagesForAgents(gatewayConfigId: String, agentIds: List<String>) {}
    override suspend fun deleteThoughtsForAgents(gatewayConfigId: String, agentIds: List<String>) {}
    override suspend fun deleteSessionsForAgents(gatewayConfigId: String, agentIds: List<String>) {}
    override suspend fun deleteAgentsByIds(gatewayConfigId: String, agentIds: List<String>) {}
    override suspend fun adoptLegacyMessages(gatewayConfigId: String) {}
    override suspend fun adoptLegacyThoughts(gatewayConfigId: String) {}
    override suspend fun adoptLegacySessions(gatewayConfigId: String) {}
    override suspend fun adoptLegacyAgents(gatewayConfigId: String) {}
    override suspend fun adoptLegacyAgentRuns(gatewayConfigId: String) {}
    override suspend fun countLegacyGatewayRows(): Int = 0
    override suspend fun countGatewayRows(gatewayConfigId: String): Int = 0
    override suspend fun rekeyMessages(oldId: String, newId: String) {}
    override suspend fun rekeyThoughts(oldId: String, newId: String) {}
    override suspend fun rekeySessions(oldId: String, newId: String) {}
    override suspend fun rekeyAgents(oldId: String, newId: String) {}
    override suspend fun rekeyAgentRuns(oldId: String, newId: String) {}
    override suspend fun rekeyGatewayData(oldId: String, newId: String): Boolean = false
    override suspend fun deleteAgentData(gatewayConfigId: String, agentId: String) {}
    override suspend fun deleteDevMockAgents(gatewayConfigId: String) {}
    override suspend fun adoptLegacyData(gatewayConfigId: String): Boolean = false
    override suspend fun updateUndeliveredMessageText(
        messageId: Int,
        gatewayConfigId: String,
        text: String,
        newClientRequestId: String,
        now: Long
    ): Int = 0
    override suspend fun deleteMessagesFrom(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        fromTs: Long,
        fromId: Int
    ): Int = 0
    override suspend fun deleteThoughtsFrom(gatewayConfigId: String, agentId: String, sessionId: String, fromTs: Long): Int = 0
    override suspend fun deleteAgentRunsFrom(gatewayConfigId: String, agentId: String, sessionId: String, fromTs: Long): Int = 0
    override suspend fun truncateConversationFrom(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        fromTs: Long,
        fromId: Int
    ) {}
    override suspend fun getLinkedRemoteIds(gatewayConfigId: String, agentId: String, sessionId: String): List<LinkedRemoteId> =
        emptyList()
    override suspend fun deleteMessagesByIds(gatewayConfigId: String, ids: List<Int>): Int = 0
}
