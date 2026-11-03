package com.universal.messenger.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.TEST_GATEWAY_CONFIG_ID
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * T4-F1 Room 10 → 11 on the JVM. The instrumented `UniversalMessengerDatabaseMigrationTest` uses
 * `MigrationTestHelper` but needs a device; this test builds the exact v10 schema from the
 * exported `schemas/…/10.json`, then opens it with the production migrations, so Room runs
 * `MIGRATION_10_11` and validates the result against the v11 entities (it throws on mismatch).
 * https://developer.android.com/training/data-storage/room/migrating-db-versions
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class Migration10To11RobolectricTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun schemaFile(version: Int): File =
        File("schemas/com.universal.messenger.db.UniversalMessengerDatabase/$version.json")

    private fun createVersion10(name: String) {
        val schema = JSONObject(schemaFile(10).readText()).getJSONObject("database")
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL(
                "INSERT INTO agents (gatewayConfigId, agentId, name, avatarUrl, description, endpoint, agentType, " +
                    "status, capabilities, runtimeCapabilitiesJson, validatedAt) VALUES " +
                    "('$TEST_GATEWAY_CONFIG_ID', 'hermes', 'Hermes', '', 'Agent', 'https://gw/hermes', 'hermes', " +
                    "'connected', '', '', 0)"
            )
            db.execSQL(
                "INSERT INTO agent_sessions (gatewayConfigId, agentId, sessionId, title, summary, status, createdAt, " +
                    "lastActivityAt, pinned, archived, source, parentSessionId, messageCount, isRemote, canDelete, " +
                    "remoteSyncedAt) VALUES ('$TEST_GATEWAY_CONFIG_ID', 'hermes', 's1', 'Old chat', '', 'active', 10, " +
                    "1234, 0, 0, 'awwal_local', NULL, 0, 0, 1, NULL)"
            )
            db.execSQL(
                "INSERT INTO chat_messages (gatewayConfigId, agentId, sessionId, senderType, textContent, cardId, " +
                    "cardSchema, timestamp, deliveryStatus, retryCount, clientRequestId, deliveryUpdatedAt, " +
                    "remoteMessageId) VALUES ('$TEST_GATEWAY_CONFIG_ID', 'hermes', 's1', 'AGENT', 'old reply', NULL, " +
                    "NULL, 1200, 'sent', 0, '', 1200, NULL)"
            )
            db.version = 10
        }
    }

    @Test
    fun migration10To11InitialisesLastReadAtAndValidates() = runBlocking {
        val name = "migration-10-11-robolectric.db"
        createVersion10(name)
        val database = Room.databaseBuilder(context, UniversalMessengerDatabase::class.java, name)
            .addMigrations(*UniversalMessengerDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val session = database.chatDao().getSession(TEST_GATEWAY_CONFIG_ID, "hermes", "s1")
            assertEquals(1234L, session?.lastReadAt)
            // Existing conversations start read: no badge flood after the upgrade.
            assertEquals(0, database.chatDao().getInboxSummaries(TEST_GATEWAY_CONFIG_ID).first().single().unreadCount)
            assertEquals(11, database.openHelper.readableDatabase.version)
        } finally {
            database.close()
            context.deleteDatabase(name)
        }
    }

    @Test
    fun exportedVersion11SchemaHasTheColumn() {
        val schema = JSONObject(schemaFile(11).readText()).getJSONObject("database")
        assertEquals(11, schema.getInt("version"))
        val entities = schema.getJSONArray("entities")
        val sessions = (0 until entities.length()).map { entities.getJSONObject(it) }
            .single { it.getString("tableName") == "agent_sessions" }
        val fields = sessions.getJSONArray("fields")
        val lastReadAt = (0 until fields.length()).map { fields.getJSONObject(it) }
            .single { it.getString("columnName") == "lastReadAt" }
        assertEquals("INTEGER", lastReadAt.getString("affinity"))
        assertEquals(true, lastReadAt.getBoolean("notNull"))
    }
}
