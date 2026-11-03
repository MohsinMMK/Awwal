package com.universal.messenger.db

import androidx.room.Database
import androidx.room.migration.Migration
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ChatMessageEntity::class, ThoughtEntity::class, AgentEntity::class, AgentSessionEntity::class, AgentRunEntity::class],
    version = 11,
    exportSchema = true
)
abstract class UniversalMessengerDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE agents ADD COLUMN agentType TEXT NOT NULL DEFAULT 'hermes'")
                db.execSQL("ALTER TABLE agents ADD COLUMN status TEXT NOT NULL DEFAULT 'connected'")
                db.execSQL("ALTER TABLE agents ADD COLUMN capabilities TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE agents ADD COLUMN validatedAt INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN sessionId TEXT NOT NULL DEFAULT 'default'")
                db.execSQL("ALTER TABLE thoughts ADD COLUMN sessionId TEXT NOT NULL DEFAULT 'default'")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agent_sessions (
                        agentId TEXT NOT NULL,
                        sessionId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        summary TEXT NOT NULL DEFAULT '',
                        status TEXT NOT NULL DEFAULT 'active',
                        createdAt INTEGER NOT NULL DEFAULT 0,
                        lastActivityAt INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(agentId, sessionId)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN deliveryStatus TEXT NOT NULL DEFAULT 'sent'")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN retryCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN clientRequestId TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE agent_sessions ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE agent_sessions ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE agents ADD COLUMN runtimeCapabilitiesJson TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS chat_messages_v8 (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        gatewayConfigId TEXT NOT NULL,
                        agentId TEXT NOT NULL,
                        sessionId TEXT NOT NULL,
                        senderType TEXT NOT NULL,
                        textContent TEXT,
                        cardId TEXT,
                        cardSchema TEXT,
                        timestamp INTEGER NOT NULL,
                        deliveryStatus TEXT NOT NULL,
                        retryCount INTEGER NOT NULL,
                        clientRequestId TEXT NOT NULL,
                        deliveryUpdatedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO chat_messages_v8 (
                        id, gatewayConfigId, agentId, sessionId, senderType, textContent,
                        cardId, cardSchema, timestamp, deliveryStatus, retryCount,
                        clientRequestId, deliveryUpdatedAt
                    )
                    SELECT id, '$LEGACY_GATEWAY_CONFIG_ID', agentId, sessionId, senderType,
                           textContent, cardId, cardSchema, timestamp, deliveryStatus,
                           retryCount, clientRequestId, timestamp
                    FROM chat_messages
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE chat_messages")
                db.execSQL("ALTER TABLE chat_messages_v8 RENAME TO chat_messages")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS thoughts_v8 (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        gatewayConfigId TEXT NOT NULL,
                        agentId TEXT NOT NULL,
                        sessionId TEXT NOT NULL,
                        state TEXT NOT NULL,
                        activity TEXT NOT NULL,
                        thought TEXT,
                        connector TEXT,
                        timestamp INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO thoughts_v8
                    SELECT id, '$LEGACY_GATEWAY_CONFIG_ID', agentId, sessionId, state,
                           activity, thought, connector, timestamp
                    FROM thoughts
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE thoughts")
                db.execSQL("ALTER TABLE thoughts_v8 RENAME TO thoughts")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agents_v8 (
                        gatewayConfigId TEXT NOT NULL,
                        agentId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        avatarUrl TEXT NOT NULL,
                        description TEXT NOT NULL,
                        endpoint TEXT NOT NULL,
                        agentType TEXT NOT NULL,
                        status TEXT NOT NULL,
                        capabilities TEXT NOT NULL,
                        runtimeCapabilitiesJson TEXT NOT NULL,
                        validatedAt INTEGER NOT NULL,
                        PRIMARY KEY(gatewayConfigId, agentId)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO agents_v8
                    SELECT '$LEGACY_GATEWAY_CONFIG_ID', agentId, name, avatarUrl, description,
                           endpoint, agentType, status, capabilities, runtimeCapabilitiesJson,
                           validatedAt
                    FROM agents
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE agents")
                db.execSQL("ALTER TABLE agents_v8 RENAME TO agents")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agent_sessions_v8 (
                        gatewayConfigId TEXT NOT NULL,
                        agentId TEXT NOT NULL,
                        sessionId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        summary TEXT NOT NULL,
                        status TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        lastActivityAt INTEGER NOT NULL,
                        pinned INTEGER NOT NULL,
                        archived INTEGER NOT NULL,
                        PRIMARY KEY(gatewayConfigId, agentId, sessionId)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO agent_sessions_v8
                    SELECT '$LEGACY_GATEWAY_CONFIG_ID', agentId, sessionId, title, summary,
                           status, createdAt, lastActivityAt, pinned, archived
                    FROM agent_sessions
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE agent_sessions")
                db.execSQL("ALTER TABLE agent_sessions_v8 RENAME TO agent_sessions")

                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_chat_messages_gatewayConfigId_agentId_sessionId_timestamp ON chat_messages (gatewayConfigId, agentId, sessionId, timestamp)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_chat_messages_gatewayConfigId_senderType_deliveryStatus_timestamp ON chat_messages (gatewayConfigId, senderType, deliveryStatus, timestamp)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_thoughts_gatewayConfigId_agentId_sessionId_timestamp ON thoughts (gatewayConfigId, agentId, sessionId, timestamp)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_agent_sessions_gatewayConfigId_agentId_lastActivityAt ON agent_sessions (gatewayConfigId, agentId, lastActivityAt)"
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE thoughts ADD COLUMN category TEXT")
                db.execSQL("ALTER TABLE thoughts ADD COLUMN runId TEXT")
                db.execSQL("ALTER TABLE thoughts ADD COLUMN eventId TEXT")
                db.execSQL("ALTER TABLE thoughts ADD COLUMN toolName TEXT")
                db.execSQL("ALTER TABLE thoughts ADD COLUMN status TEXT")
                db.execSQL("ALTER TABLE thoughts ADD COLUMN durationMs INTEGER")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS agent_runs (
                        localRunId TEXT NOT NULL,
                        clientRequestId TEXT NOT NULL,
                        messageId INTEGER NOT NULL,
                        gatewayConfigId TEXT NOT NULL,
                        agentId TEXT NOT NULL,
                        sessionId TEXT NOT NULL,
                        runId TEXT,
                        phase TEXT NOT NULL,
                        startedAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        completedAt INTEGER,
                        currentActivity TEXT,
                        activityStepsJson TEXT NOT NULL,
                        partialResponse TEXT NOT NULL,
                        terminalError TEXT,
                        PRIMARY KEY(localRunId),
                        FOREIGN KEY(messageId) REFERENCES chat_messages(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_agent_runs_messageId ON agent_runs(messageId)")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_agent_runs_gatewayConfigId_agentId_sessionId_updatedAt ON agent_runs(gatewayConfigId, agentId, sessionId, updatedAt)"
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN remoteMessageId TEXT")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_chat_messages_gatewayConfigId_agentId_sessionId_remoteMessageId " +
                        "ON chat_messages(gatewayConfigId, agentId, sessionId, remoteMessageId)"
                )
                db.execSQL("ALTER TABLE agent_sessions ADD COLUMN source TEXT NOT NULL DEFAULT 'awwal_local'")
                db.execSQL("ALTER TABLE agent_sessions ADD COLUMN parentSessionId TEXT")
                db.execSQL("ALTER TABLE agent_sessions ADD COLUMN messageCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE agent_sessions ADD COLUMN isRemote INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE agent_sessions ADD COLUMN canDelete INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE agent_sessions ADD COLUMN remoteSyncedAt INTEGER")
            }
        }

        /**
         * T4-F1: per-conversation read marker for real unread counts. Existing conversations
         * start read (`lastReadAt = lastActivityAt`) so upgrading never floods Home with badges.
         */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE agent_sessions ADD COLUMN lastReadAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE agent_sessions SET lastReadAt = lastActivityAt")
            }
        }

        val ALL_MIGRATIONS = arrayOf(
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11
        )
    }
}

const val LEGACY_GATEWAY_CONFIG_ID = "__legacy_gateway_v7__"
