package com.universal.messenger.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages WHERE agentId = :agentId ORDER BY timestamp ASC")
    fun getMessages(agentId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM thoughts WHERE agentId = :agentId ORDER BY timestamp ASC")
    fun getThoughts(agentId: String): Flow<List<ThoughtEntity>>

    @Query("SELECT * FROM agents")
    fun getAgents(): Flow<List<AgentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAgent(agent: AgentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertThought(thought: ThoughtEntity)

    @Query("DELETE FROM chat_messages WHERE agentId = :agentId")
    suspend fun clearMessagesForAgent(agentId: String)

    @Query("DELETE FROM thoughts WHERE agentId = :agentId")
    suspend fun clearThoughtsForAgent(agentId: String)

    @Query("DELETE FROM chat_messages")
    suspend fun clearMessages()

    @Query("DELETE FROM thoughts")
    suspend fun clearThoughts()
}
