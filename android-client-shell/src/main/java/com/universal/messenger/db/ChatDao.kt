package com.universal.messenger.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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
            COALESCE(s.sessionId, 'default') AS sessionId,
            COALESCE(s.title, a.name) AS sessionTitle,
            COALESCE(m.textContent, s.summary, 'Ready to chat') AS previewText,
            COALESCE(m.timestamp, s.lastActivityAt, a.validatedAt) AS lastActivityAt,
            0 AS unreadCount
        FROM agents a
        LEFT JOIN agent_sessions s
            ON s.agentId = a.agentId
           AND s.lastActivityAt = (
               SELECT MAX(lastActivityAt)
               FROM agent_sessions
               WHERE agentId = a.agentId
           )
        LEFT JOIN chat_messages m
            ON m.id = (
                SELECT id
                FROM chat_messages
                WHERE agentId = a.agentId
                  AND sessionId = COALESCE(s.sessionId, 'default')
                ORDER BY timestamp DESC
                LIMIT 1
            )
        ORDER BY lastActivityAt DESC
        """
    )
    fun getInboxSummaries(): Flow<List<AgentInboxSummary>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgent(agent: AgentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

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

    @Query("DELETE FROM chat_messages")
    suspend fun clearMessages()

    @Query("DELETE FROM thoughts")
    suspend fun clearThoughts()
}
