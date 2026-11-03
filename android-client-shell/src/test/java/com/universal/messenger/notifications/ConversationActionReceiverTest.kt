package com.universal.messenger.notifications

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.universal.messenger.conversations.ActiveGatewayResolver
import com.universal.messenger.conversations.ConversationKey
import com.universal.messenger.conversations.ConversationLaunchIntents
import com.universal.messenger.conversations.ConversationLaunchIntents.putKeyExtras
import com.universal.messenger.conversations.ConversationReplySender
import com.universal.messenger.conversations.ConversationSurfaces
import com.universal.messenger.conversations.ConversationVisibility
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.db.ChatMessageEntity
import com.universal.messenger.db.UniversalMessengerDatabase
import com.universal.messenger.prefs.GatewayConnectionConfig
import com.universal.messenger.work.AgentRetryWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import android.app.Notification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * T4-F1 notification actions against a real in-memory Room database and the WorkManager test
 * driver (https://developer.android.com/develop/background-work/background-tasks/testing/persistent/integration-testing).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ConversationActionReceiverTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: UniversalMessengerDatabase
    private val gatewayConfig = MutableStateFlow(
        GatewayConnectionConfig(baseUrlOverride = "https://gateway.example.test", apiKeyOverride = "test-key")
    )
    private val resolver = ActiveGatewayResolver(gatewayConfig, defaultBaseUrl = "", defaultApiKey = "")
    private lateinit var key: ConversationKey
    private var updateBlocked = false
    private val enqueued = mutableListOf<Int>()
    private var failEnqueue = false
    private val aliases = MutableStateFlow<Map<String, String>>(emptyMap())
    private lateinit var surfaces: ConversationSurfaces
    private lateinit var handler: ConversationActionHandler
    private val notificationManager get() = context.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() = runBlocking {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        database = Room.inMemoryDatabaseBuilder(context, UniversalMessengerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val configId = requireNotNull(resolver.current()).configId
        key = ConversationKey(configId, "hermes", "s1")
        val dao = database.chatDao()
        dao.insertAgent(AgentEntity(configId, "hermes", "Hermes", "", "Agent", "https://gateway.example.test/hermes"))
        dao.upsertSession(
            AgentSessionEntity(configId, "hermes", "s1", title = "Deploy plan", lastActivityAt = 100, lastReadAt = 100)
        )
        dao.insertMessage(
            ChatMessageEntity(
                gatewayConfigId = configId, agentId = "hermes", sessionId = "s1", senderType = "AGENT",
                textContent = "Deployment finished.", cardId = null, cardSchema = null, timestamp = 200
            )
        )
        surfaces = ConversationSurfaces(
            context = context,
            daoProvider = { database.chatDao() },
            resolver = resolver,
            replySenderFactory = { chatDao, gatewayResolver ->
                ConversationReplySender(
                    dao = chatDao,
                    resolver = gatewayResolver,
                    blocksNewRuns = { updateBlocked },
                    cooldowns = null,
                    enqueue = { messageId, baseUrl, configId2, delay ->
                        if (failEnqueue) throw IllegalStateException("WorkManager unavailable")
                        enqueued += messageId
                        AgentRetryWorker.enqueue(context, messageId, baseUrl, configId2, delay)
                    }
                )
            },
            agentAliases = { aliases }
        )
        handler = ConversationActionHandler(context, surfaces, clock = { 500L })
    }

    @After
    fun tearDown() {
        ConversationActionReceiver.handlerOverride = null
        ConversationVisibility.update(null)
        database.close()
    }

    private fun actionIntent(action: String, text: CharSequence? = null): Intent {
        val intent = Intent(context, ConversationActionReceiver::class.java)
            .setAction(action)
            .setData(ConversationLaunchIntents.conversationUri(key))
            .putKeyExtras(key)
        if (text != null) {
            val remoteInput = RemoteInput.Builder(ConversationNotificationBuilder.KEY_TEXT_REPLY).build()
            RemoteInput.addResultsToIntent(
                arrayOf(remoteInput),
                intent,
                Bundle().apply { putCharSequence(ConversationNotificationBuilder.KEY_TEXT_REPLY, text) }
            )
        }
        return intent
    }

    private fun postedConversation() =
        shadowOf(notificationManager).getNotification(key.notificationTag, ConversationNotificationBuilder.NOTIFICATION_ID)

    private fun userRows() = runBlocking {
        database.chatDao().getRecentTextMessages(key.gatewayConfigId, key.agentId, key.sessionId, 20)
            .filter { it.senderType == "USER" }
    }

    @Test
    fun replyQueuesOneUserRowEnqueuesUniqueWorkAndKeepsTheNotification() = runBlocking {
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "  Ship it  "))

        val rows = userRows()
        assertEquals(1, rows.size)
        val row = rows.single()
        assertEquals("Ship it", row.textContent)
        assertEquals("queued", row.deliveryStatus)
        assertTrue(row.clientRequestId.startsWith("hermes_s1_"))
        assertEquals(listOf(row.id), enqueued)
        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork("awwal_retry_message_${row.id}").get()
        assertEquals(1, infos.size)
        assertTrue(infos.single().state == WorkInfo.State.ENQUEUED || infos.single().state == WorkInfo.State.RUNNING)

        val notification = requireNotNull(postedConversation())
        val style = requireNotNull(NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification))
        assertEquals("Ship it", style.messages.last().text.toString())
        assertNull(style.messages.last().person)
        assertEquals("Deployment finished.", style.messages.first().text.toString())
        assertEquals(2, NotificationCompat.getActionCount(notification))
    }

    @Test
    fun invalidRepliesStoreNothing() = runBlocking {
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "   "))
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "x".repeat(8_001)))
        assertTrue(userRows().isEmpty())
        assertTrue(enqueued.isEmpty())
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(requireNotNull(postedConversation()))
        assertTrue(style!!.messages.last().text.toString().startsWith("Couldn't send:"))

        // Exactly 8 000 characters is accepted.
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "y".repeat(8_000)))
        assertEquals(1, userRows().size)
    }

    @Test
    fun wrongGatewayIsRejectedAndNotStored() = runBlocking {
        gatewayConfig.value = GatewayConnectionConfig(baseUrlOverride = "https://other.example.test", apiKeyOverride = "k")
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "hello"))
        assertTrue(userRows().isEmpty())
        val notification = requireNotNull(postedConversation())
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        assertEquals("Gateway changed. Open Awwal to review.", style!!.messages.last().text.toString())
        assertEquals(1, NotificationCompat.getActionCount(notification))
    }

    @Test
    fun missingSessionAndUpdateGateAreRejected() = runBlocking {
        updateBlocked = true
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "hello"))
        assertTrue(userRows().isEmpty())
        assertEquals(
            "Finish the Awwal update to send.",
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(requireNotNull(postedConversation()))!!
                .messages.last().text.toString()
        )

        updateBlocked = false
        database.chatDao().deleteSessionData(key.gatewayConfigId, key.agentId, key.sessionId)
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "hello"))
        assertTrue(userRows().isEmpty())
        assertTrue(enqueued.isEmpty())
    }

    @Test
    fun markReadUpdatesLastReadAtAndCancelsTheNotification() = runBlocking {
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "hello"))
        assertNotNull(postedConversation())

        handler.handle(actionIntent(ConversationActionReceiver.ACTION_MARK_READ))
        assertEquals(500L, database.chatDao().getSession(key.gatewayConfigId, "hermes", "s1")?.lastReadAt)
        assertNull(postedConversation())
    }

    @Test
    fun receiverDeliversThroughGoAsync() {
        ConversationActionReceiver.handlerOverride = handler
        context.sendBroadcast(actionIntent(ConversationActionReceiver.ACTION_REPLY, "from broadcast"))
        shadowOf(Looper.getMainLooper()).idle()
        val deadline = System.currentTimeMillis() + 5_000
        while (userRows().isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals("from broadcast", userRows().single().textContent)
    }

    @Test
    fun intentsWithMismatchedDataAreIgnored() = runBlocking {
        val other = ConversationKey(key.gatewayConfigId, "hermes", "s2")
        val forged = actionIntent(ConversationActionReceiver.ACTION_REPLY, "hello")
            .setData(ConversationLaunchIntents.conversationUri(other))
        handler.handle(forged)
        assertTrue(userRows().isEmpty())
    }

    private fun lastLine(notification: Notification?) =
        NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(requireNotNull(notification))!!
            .messages.last().text.toString()

    @Test
    fun enqueueFailureMarksTheRowFailedAndTheFailureRepostKeepsReply() = runBlocking {
        failEnqueue = true
        val intent = actionIntent(ConversationActionReceiver.ACTION_REPLY, "hello")
        assertTrue(runCatching { handler.handle(intent) }.isFailure)
        // No orphaned `queued` row: the timeline offers Retry for it.
        assertEquals("failed", userRows().single().deliveryStatus)

        handler.reportFailure(intent)
        val notification = requireNotNull(postedConversation())
        assertEquals("Couldn't send: something went wrong. Open Awwal to retry.", lastLine(notification))
        assertEquals(2, NotificationCompat.getActionCount(notification))
        assertTrue(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
    }

    @Test
    fun receiverRepostsTheFailureLineWhenTheActionThrows() {
        failEnqueue = true
        ConversationActionReceiver.handlerOverride = handler
        context.sendBroadcast(actionIntent(ConversationActionReceiver.ACTION_REPLY, "from broadcast"))
        shadowOf(Looper.getMainLooper()).idle()
        val deadline = System.currentTimeMillis() + 5_000
        while (postedConversation() == null && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals("Couldn't send: something went wrong. Open Awwal to retry.", lastLine(postedConversation()))
    }

    @Test
    fun replyEchoIsQuietAndAVisibleConversationLeavesNoSendingNotification() = runBlocking {
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "hello"))
        assertTrue(requireNotNull(postedConversation()).flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)

        ConversationVisibility.update(key)
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "again"))
        assertEquals(2, userRows().size)
        assertNull(postedConversation())
    }

    @Test
    fun backgroundLabelsUseTheLocalAliasLikeTheViewModel() = runBlocking {
        aliases.value = mapOf("hermes" to "Ops")
        assertEquals("Ops" to "Deploy plan", surfaces.labels(key))
        handler.handle(actionIntent(ConversationActionReceiver.ACTION_REPLY, "hello"))
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(requireNotNull(postedConversation()))!!
        assertEquals("Ops", style.messages.first().person?.name)

        aliases.value = emptyMap()
        assertEquals("Hermes" to "Deploy plan", surfaces.labels(key))
    }
}
