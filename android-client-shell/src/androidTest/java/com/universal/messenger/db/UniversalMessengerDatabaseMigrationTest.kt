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

    companion object {
        private const val TEST_DB_2_TO_3 = "migration-test-2-3.db"
        private const val TEST_DB_3_TO_4 = "migration-test-3-4.db"
        private const val TEST_DB_4_TO_5 = "migration-test-4-5.db"
        private const val TEST_DB_5_TO_6 = "migration-test-5-6.db"
        private const val TEST_DB_6_TO_7 = "migration-test-6-7.db"
    }
}
