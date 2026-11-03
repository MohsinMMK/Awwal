package com.universal.messenger.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UniversalMessengerDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        UniversalMessengerDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun migration2To3AddsAgentMetadataColumnsWithDefaults() {
        helper.createDatabase(TEST_DB_2_TO_3, 2).apply {
            execSQL(
                """
                INSERT INTO agents (agentId, name, avatarUrl, description, endpoint)
                VALUES ('hermes', 'Hermes', '', 'Travel agent', 'http://localhost/hermes')
                """.trimIndent()
            )

            UniversalMessengerDatabase.MIGRATION_2_3.migrate(this)

            query(
                """
                SELECT name, agentType, status, capabilities, validatedAt
                FROM agents
                WHERE agentId = 'hermes'
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Hermes", cursor.getString(0))
                assertEquals("hermes", cursor.getString(1))
                assertEquals("connected", cursor.getString(2))
                assertEquals("", cursor.getString(3))
                assertEquals(0L, cursor.getLong(4))
            }
            close()
        }
    }

    @Test
    fun migration3To4BackfillsSessionIdsAndCreatesAgentSessionsTable() {
        helper.createDatabase(TEST_DB_3_TO_4, 3).apply {
            execSQL(
                """
                INSERT INTO chat_messages (agentId, senderType, textContent, cardId, cardSchema, timestamp)
                VALUES ('hermes', 'USER', 'hello', NULL, NULL, 100)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO thoughts (agentId, state, activity, thought, connector, timestamp)
                VALUES ('hermes', 'RUNNING', 'Thinking', 'Planning', 'gateway', 101)
                """.trimIndent()
            )

            UniversalMessengerDatabase.MIGRATION_3_4.migrate(this)

            query(
                """
                SELECT sessionId, textContent
                FROM chat_messages
                WHERE agentId = 'hermes'
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("default", cursor.getString(0))
                assertEquals("hello", cursor.getString(1))
            }

            query(
                """
                SELECT sessionId, activity
                FROM thoughts
                WHERE agentId = 'hermes'
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("default", cursor.getString(0))
                assertEquals("Thinking", cursor.getString(1))
            }

            query(
                """
                SELECT name
                FROM sqlite_master
                WHERE type = 'table' AND name = 'agent_sessions'
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("agent_sessions", cursor.getString(0))
            }
            close()
        }
    }

    @Test
    fun migration4To5AddsDeliveryRetryAndClientRequestColumns() {
        helper.createDatabase(TEST_DB_4_TO_5, 4).apply {
            execSQL(
                """
                INSERT INTO chat_messages (agentId, sessionId, senderType, textContent, cardId, cardSchema, timestamp)
                VALUES ('hermes', 'default', 'USER', 'queued hello', NULL, NULL, 200)
                """.trimIndent()
            )

            UniversalMessengerDatabase.MIGRATION_4_5.migrate(this)

            query(
                """
                SELECT deliveryStatus, retryCount, clientRequestId
                FROM chat_messages
                WHERE agentId = 'hermes'
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("sent", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
                assertEquals("", cursor.getString(2))
            }
            close()
        }
    }

    @Test
    fun migration5To6AddsSessionPinArchiveFlags() {
        helper.createDatabase(TEST_DB_5_TO_6, 5).apply {
            execSQL(
                """
                INSERT INTO agent_sessions (agentId, sessionId, title, summary, status, createdAt, lastActivityAt)
                VALUES ('hermes', 'default', 'Hermes', 'starter chat', 'active', 300, 301)
                """.trimIndent()
            )

            UniversalMessengerDatabase.MIGRATION_5_6.migrate(this)

            query(
                """
                SELECT pinned, archived
                FROM agent_sessions
                WHERE agentId = 'hermes' AND sessionId = 'default'
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
                assertEquals(0, cursor.getInt(1))
            }
            close()
        }
    }

    @Test
    fun migration6To7AddsRuntimeCapabilitiesJsonDefault() {
        helper.createDatabase(TEST_DB_6_TO_7, 6).apply {
            execSQL(
                """
                INSERT INTO agents (agentId, name, avatarUrl, description, endpoint, agentType, status, capabilities, validatedAt)
                VALUES ('hermes', 'Hermes', '', 'Runtime agent', 'http://localhost/hermes', 'hermes', 'connected', 'chat,tools', 400)
                """.trimIndent()
            )

            UniversalMessengerDatabase.MIGRATION_6_7.migrate(this)

            query(
                """
                SELECT runtimeCapabilitiesJson
                FROM agents
                WHERE agentId = 'hermes'
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("", cursor.getString(0))
            }
            close()
        }
    }

    @Test
    fun migration7To8ScopesEveryPersistedTableWithoutLosingRows() {
        helper.createDatabase(TEST_DB_7_TO_8, 7).apply {
            execSQL(
                """
                INSERT INTO agents (agentId, name, avatarUrl, description, endpoint, agentType, status, capabilities, runtimeCapabilitiesJson, validatedAt)
                VALUES ('hermes', 'Hermes', '', 'Runtime agent', 'https://gateway.example/agents/hermes', 'hermes', 'connected', 'chat', '', 500)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO agent_sessions (agentId, sessionId, title, summary, status, createdAt, lastActivityAt, pinned, archived)
                VALUES ('hermes', 'default', 'Hermes', 'starter chat', 'active', 501, 502, 0, 0)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO chat_messages (id, agentId, sessionId, senderType, textContent, cardId, cardSchema, timestamp, deliveryStatus, retryCount, clientRequestId)
                VALUES (42, 'hermes', 'default', 'USER', 'hello', NULL, NULL, 503, 'queued', 1, 'request-1')
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO thoughts (agentId, sessionId, state, activity, thought, connector, timestamp)
                VALUES ('hermes', 'default', 'RUNNING', 'Thinking', 'Planning', 'gateway', 504)
                """.trimIndent()
            )
            close()
        }

        helper.runMigrationsAndValidate(
            TEST_DB_7_TO_8,
            8,
            true,
            UniversalMessengerDatabase.MIGRATION_7_8
        ).apply {
            listOf("agents", "agent_sessions", "chat_messages", "thoughts").forEach { table ->
                query("SELECT gatewayConfigId FROM $table").use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(LEGACY_GATEWAY_CONFIG_ID, cursor.getString(0))
                }
            }
            query(
                "SELECT timestamp, deliveryUpdatedAt FROM chat_messages WHERE id = 42"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(503L, cursor.getLong(0))
                assertEquals(503L, cursor.getLong(1))
            }
            execSQL(
                """
                INSERT INTO chat_messages (
                    gatewayConfigId, agentId, sessionId, senderType, textContent,
                    cardId, cardSchema, timestamp, deliveryStatus, retryCount,
                    clientRequestId, deliveryUpdatedAt
                ) VALUES (
                    '$LEGACY_GATEWAY_CONFIG_ID', 'hermes', 'default', 'AGENT',
                    'after migration', NULL, NULL, 505, 'sent', 0, 'request-2', 505
                )
                """.trimIndent()
            )
            query("SELECT id FROM chat_messages WHERE clientRequestId = 'request-2'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.getInt(0) > 42)
            }
            close()
        }
    }

    @Test
    fun migration8To9AddsRunLedgerWithoutChangingConversationRows() {
        helper.createDatabase(TEST_DB_8_TO_9, 8).apply {
            execSQL(
                """
                INSERT INTO chat_messages (
                    id, gatewayConfigId, agentId, sessionId, senderType, textContent,
                    cardId, cardSchema, timestamp, deliveryStatus, retryCount,
                    clientRequestId, deliveryUpdatedAt
                ) VALUES (77, '$LEGACY_GATEWAY_CONFIG_ID', 'hermes', 'default', 'USER',
                    'preserve me', NULL, NULL, 700, 'accepted', 0, 'request-77', 701)
                """.trimIndent()
            )
            close()
        }

        helper.runMigrationsAndValidate(
            TEST_DB_8_TO_9,
            9,
            true,
            UniversalMessengerDatabase.MIGRATION_8_9
        ).apply {
            query("SELECT textContent, deliveryStatus, deliveryUpdatedAt FROM chat_messages WHERE id = 77").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("preserve me", cursor.getString(0))
                assertEquals("accepted", cursor.getString(1))
                assertEquals(701L, cursor.getLong(2))
            }
            execSQL(
                """
                INSERT INTO agent_runs (
                    localRunId, clientRequestId, messageId, gatewayConfigId, agentId,
                    sessionId, runId, phase, startedAt, updatedAt, completedAt,
                    currentActivity, activityStepsJson, partialResponse, terminalError
                ) VALUES ('local-77', 'request-77', 77, '$LEGACY_GATEWAY_CONFIG_ID',
                    'hermes', 'default', 'run-77', 'RUNNING', 700, 701, NULL,
                    'Working', '[]', 'partial', NULL)
                """.trimIndent()
            )
            execSQL("PRAGMA foreign_keys=ON")
            execSQL("DELETE FROM chat_messages WHERE id = 77")
            query("SELECT COUNT(*) FROM agent_runs WHERE localRunId = 'local-77'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            close()
        }
    }

    @Test
    fun migration9To10PreservesLocalChatsAndAddsRemoteIdentityColumns() {
        helper.createDatabase(TEST_DB_9_TO_10, 9).apply {
            execSQL(
                """
                INSERT INTO agent_sessions (
                    gatewayConfigId, agentId, sessionId, title, summary, status,
                    createdAt, lastActivityAt, pinned, archived
                ) VALUES ('$LEGACY_GATEWAY_CONFIG_ID', 'hermes', 'legacy-local',
                    'Legacy', 'Readable history', 'active', 800, 801, 1, 0)
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO chat_messages (
                    gatewayConfigId, agentId, sessionId, senderType, textContent,
                    cardId, cardSchema, timestamp, deliveryStatus, retryCount,
                    clientRequestId, deliveryUpdatedAt
                ) VALUES ('$LEGACY_GATEWAY_CONFIG_ID', 'hermes', 'legacy-local', 'USER',
                    'keep me', NULL, NULL, 801, 'sent', 0, '', 801)
                """.trimIndent()
            )
            close()
        }

        helper.runMigrationsAndValidate(
            TEST_DB_9_TO_10,
            10,
            true,
            UniversalMessengerDatabase.MIGRATION_9_10
        ).apply {
            query(
                "SELECT source, isRemote, canDelete, remoteSyncedAt, messageCount FROM agent_sessions"
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("awwal_local", cursor.getString(0))
                assertEquals(0, cursor.getInt(1))
                assertEquals(1, cursor.getInt(2))
                assertTrue(cursor.isNull(3))
                assertEquals(0, cursor.getInt(4))
            }
            query("SELECT textContent, remoteMessageId FROM chat_messages").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("keep me", cursor.getString(0))
                assertTrue(cursor.isNull(1))
            }
            close()
        }
    }

    @Test
    fun migration2To10RunsTheCompleteProductionMigrationChain() {
        helper.createDatabase(TEST_DB_2_TO_10, 2).apply {
            execSQL(
                """
                INSERT INTO agents (agentId, name, avatarUrl, description, endpoint)
                VALUES ('hermes', 'Hermes', '', 'Legacy agent', 'http://localhost/hermes')
                """.trimIndent()
            )
            execSQL(
                """
                INSERT INTO chat_messages (agentId, senderType, textContent, cardId, cardSchema, timestamp)
                VALUES ('hermes', 'USER', 'legacy hello', NULL, NULL, 600)
                """.trimIndent()
            )
            close()
        }

        helper.runMigrationsAndValidate(
            TEST_DB_2_TO_10,
            11,
            true,
            *UniversalMessengerDatabase.ALL_MIGRATIONS
        ).apply {
            query(
                """
                SELECT gatewayConfigId, sessionId, deliveryStatus, deliveryUpdatedAt, textContent
                FROM chat_messages
                """.trimIndent()
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(LEGACY_GATEWAY_CONFIG_ID, cursor.getString(0))
                assertEquals("default", cursor.getString(1))
                assertEquals("sent", cursor.getString(2))
                assertEquals(600L, cursor.getLong(3))
                assertEquals("legacy hello", cursor.getString(4))
            }
            close()
        }
    }

    @Test
    fun migration10To11InitialisesLastReadAt() {
        helper.createDatabase(TEST_DB_10_TO_11, 10).apply {
            execSQL(
                """
                INSERT INTO agent_sessions (
                    gatewayConfigId, agentId, sessionId, title, summary, status,
                    createdAt, lastActivityAt, pinned, archived, source, parentSessionId,
                    messageCount, isRemote, canDelete, remoteSyncedAt
                ) VALUES ('$LEGACY_GATEWAY_CONFIG_ID', 'hermes', 'local', 'Local', '', 'active',
                    900, 950, 0, 0, 'awwal_local', NULL, 0, 0, 1, NULL)
                """.trimIndent()
            )
            close()
        }

        helper.runMigrationsAndValidate(
            TEST_DB_10_TO_11,
            11,
            true,
            UniversalMessengerDatabase.MIGRATION_10_11
        ).apply {
            query("SELECT lastActivityAt, lastReadAt FROM agent_sessions").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(950L, cursor.getLong(0))
                assertEquals(950L, cursor.getLong(1))
            }
            close()
        }
    }

    companion object {
        private const val TEST_DB_10_TO_11 = "migration-test-10-11.db"
        private const val TEST_DB_2_TO_3 = "migration-test-2-3.db"
        private const val TEST_DB_3_TO_4 = "migration-test-3-4.db"
        private const val TEST_DB_4_TO_5 = "migration-test-4-5.db"
        private const val TEST_DB_5_TO_6 = "migration-test-5-6.db"
        private const val TEST_DB_6_TO_7 = "migration-test-6-7.db"
        private const val TEST_DB_7_TO_8 = "migration-test-7-8.db"
        private const val TEST_DB_8_TO_9 = "migration-test-8-9.db"
        private const val TEST_DB_9_TO_10 = "migration-test-9-10.db"
        private const val TEST_DB_2_TO_10 = "migration-test-2-10.db"
    }
}
