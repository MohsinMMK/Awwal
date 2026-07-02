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
    private val emptyAgents: Flow<List<AgentEntity>> = flowOf(emptyList())
    private val emptySessions: Flow<List<AgentSessionEntity>> = flowOf(emptyList())
    private val emptyInbox: Flow<List<AgentInboxSummary>> = flowOf(emptyList())

    override fun getMessages(agentId: String, sessionId: String): Flow<List<ChatMessageEntity>> = emptyMessages
    override fun getThoughts(agentId: String, sessionId: String): Flow<List<ThoughtEntity>> = emptyThoughts
    override fun getAgents(): Flow<List<AgentEntity>> = emptyAgents
    override fun getSessionsForAgent(agentId: String): Flow<List<AgentSessionEntity>> = emptySessions
    override fun getInboxSummaries(): Flow<List<AgentInboxSummary>> = emptyInbox

    override suspend fun insertAgent(agent: AgentEntity) {}
    override suspend fun insertMessage(message: ChatMessageEntity): Long = 0L
    override suspend fun getMessageById(messageId: Int): ChatMessageEntity? = null
    override suspend fun deleteMessage(messageId: Int) {}
    override suspend fun getRetryableUserMessages(): List<ChatMessageEntity> = emptyList()
    override suspend fun updateMessageDeliveryStatus(
        messageId: Int,
        status: String,
        timestamp: Long,
        retryIncrement: Int
    ) {}

    override suspend fun insertThought(thought: ThoughtEntity) {}
    override suspend fun upsertSession(session: AgentSessionEntity) {}
    override suspend fun updateSessionSummary(
        agentId: String,
        sessionId: String,
        summary: String,
        lastActivityAt: Long
    ) {}

    override suspend fun clearMessagesForSession(agentId: String, sessionId: String) {}
    override suspend fun clearThoughtsForSession(agentId: String, sessionId: String) {}
    override suspend fun deleteSession(agentId: String, sessionId: String) {}
    override suspend fun renameSession(agentId: String, sessionId: String, title: String) {}
    override suspend fun setSessionPinned(agentId: String, sessionId: String, pinned: Boolean) {}
    override suspend fun setSessionArchived(agentId: String, sessionId: String, archived: Boolean) {}
    override suspend fun clearMessages() {}
    override suspend fun clearThoughts() {}

    override suspend fun getDevMockAgentIds(): List<String> = emptyList()
    override suspend fun deleteMessagesForAgents(agentIds: List<String>) {}
    override suspend fun deleteThoughtsForAgents(agentIds: List<String>) {}
    override suspend fun deleteSessionsForAgents(agentIds: List<String>) {}
    override suspend fun deleteAgentsByIds(agentIds: List<String>) {}
    override suspend fun deleteAgentData(agentId: String) {}
    override suspend fun deleteDevMockAgents() {}
}
