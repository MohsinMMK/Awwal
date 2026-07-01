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
    @Query("SELECT * FROM chat_messages WHERE agentId = :agentId AND sessionId = :sessionId ORDER BY timestamp ASC")
    fun getMessages(agentId: String, sessionId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM thoughts WHERE agentId = :agentId AND sessionId = :sessionId ORDER BY timestamp ASC")
    fun getThoughts(agentId: String, sessionId: String): Flow<List<ThoughtEntity>>

    @Query("SELECT * FROM agents")
    fun getAgents(): Flow<List<AgentEntity>>

    @Query("SELECT * FROM agent_sessions WHERE agentId = :agentId ORDER BY lastActivityAt DESC, createdAt DESC")
    fun getSessionsForAgent(agentId: String): Flow<List<AgentSessionEntity>>

    @Query(
        """
        SELECT
            a.agentId AS agentId,
            a.name AS agentName,
            a.description AS agentDescription,
            a.status AS agentStatus,
            m.sessionId AS sessionId,
            COALESCE(s.title, a.name) AS sessionTitle,
            m.textContent AS previewText,
            m.timestamp AS lastActivityAt,
            0 AS unreadCount,
            COALESCE(s.pinned, 0) AS pinned,
            COALESCE(s.archived, 0) AS archived
        FROM chat_messages m
        INNER JOIN agents a
            ON a.agentId = m.agentId
        LEFT JOIN agent_sessions s
            ON s.agentId = m.agentId
           AND s.sessionId = m.sessionId
        WHERE m.id = (
            SELECT latest.id
            FROM chat_messages latest
            WHERE latest.agentId = m.agentId
              AND latest.sessionId = m.sessionId
            ORDER BY latest.timestamp DESC
            LIMIT 1
        )
        ORDER BY m.timestamp DESC
        """
    )
    fun getInboxSummaries(): Flow<List<AgentInboxSummary>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgent(agent: AgentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("SELECT * FROM chat_messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: Int): ChatMessageEntity?

    @Query("DELETE FROM chat_messages WHERE id = :messageId")
    suspend fun deleteMessage(messageId: Int)

    @Query("SELECT * FROM chat_messages WHERE senderType = 'USER' AND deliveryStatus IN ('failed', 'queued') ORDER BY timestamp ASC")
    suspend fun getRetryableUserMessages(): List<ChatMessageEntity>

    @Query(
        """
        UPDATE chat_messages
        SET deliveryStatus = :status,
            retryCount = retryCount + :retryIncrement,
            timestamp = :timestamp
        WHERE id = :messageId
        """
    )
    suspend fun updateMessageDeliveryStatus(
        messageId: Int,
        status: String,
        timestamp: Long,
        retryIncrement: Int = 0
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertThought(thought: ThoughtEntity)

    @Upsert
    suspend fun upsertSession(session: AgentSessionEntity)

    @Query(
        """
        UPDATE agent_sessions
        SET summary = :summary,
            lastActivityAt = :lastActivityAt
        WHERE agentId = :agentId AND sessionId = :sessionId
        """
    )
    suspend fun updateSessionSummary(
        agentId: String,
        sessionId: String,
        summary: String,
        lastActivityAt: Long
    )

    @Query("DELETE FROM chat_messages WHERE agentId = :agentId AND sessionId = :sessionId")
    suspend fun clearMessagesForSession(agentId: String, sessionId: String)

    @Query("DELETE FROM thoughts WHERE agentId = :agentId AND sessionId = :sessionId")
    suspend fun clearThoughtsForSession(agentId: String, sessionId: String)

    @Query("DELETE FROM agent_sessions WHERE agentId = :agentId AND sessionId = :sessionId")
    suspend fun deleteSession(agentId: String, sessionId: String)

    @Query("UPDATE agent_sessions SET title = :title WHERE agentId = :agentId AND sessionId = :sessionId")
    suspend fun renameSession(agentId: String, sessionId: String, title: String)

    @Query("UPDATE agent_sessions SET pinned = :pinned WHERE agentId = :agentId AND sessionId = :sessionId")
    suspend fun setSessionPinned(agentId: String, sessionId: String, pinned: Boolean)

    @Query("UPDATE agent_sessions SET archived = :archived WHERE agentId = :agentId AND sessionId = :sessionId")
    suspend fun setSessionArchived(agentId: String, sessionId: String, archived: Boolean)

    @Query("DELETE FROM chat_messages")
    suspend fun clearMessages()

    @Query("DELETE FROM thoughts")
    suspend fun clearThoughts()

    @Query(
        """
        SELECT agentId FROM agents
        WHERE endpoint LIKE '%/api/mock-agents/%'
           OR endpoint LIKE 'http://10.0.2.2:%'
           OR endpoint LIKE 'http://localhost:%'
           OR endpoint LIKE 'http://127.0.0.1:%'
        """
    )
    suspend fun getDevMockAgentIds(): List<String>

    @Query("DELETE FROM chat_messages WHERE agentId IN (:agentIds)")
    suspend fun deleteMessagesForAgents(agentIds: List<String>)

    @Query("DELETE FROM thoughts WHERE agentId IN (:agentIds)")
    suspend fun deleteThoughtsForAgents(agentIds: List<String>)

    @Query("DELETE FROM agent_sessions WHERE agentId IN (:agentIds)")
    suspend fun deleteSessionsForAgents(agentIds: List<String>)

    @Query("DELETE FROM agents WHERE agentId IN (:agentIds)")
    suspend fun deleteAgentsByIds(agentIds: List<String>)

    @Transaction
    suspend fun deleteAgentData(agentId: String) {
        val agentIds = listOf(agentId)
        deleteMessagesForAgents(agentIds)
        deleteThoughtsForAgents(agentIds)
        deleteSessionsForAgents(agentIds)
        deleteAgentsByIds(agentIds)
    }

    @Transaction
    suspend fun deleteDevMockAgents() {
        val agentIds = getDevMockAgentIds()
        if (agentIds.isEmpty()) return
        deleteMessagesForAgents(agentIds)
        deleteThoughtsForAgents(agentIds)
        deleteSessionsForAgents(agentIds)
        deleteAgentsByIds(agentIds)
    }
}
