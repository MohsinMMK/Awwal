package com.universal.messenger.work

import android.content.Context
import androidx.room.Room
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.universal.messenger.BuildConfig
import com.universal.messenger.db.ChatMessageEntity
import com.universal.messenger.db.ThoughtEntity
import com.universal.messenger.db.UniversalMessengerDatabase
import com.universal.messenger.model.FrameType
import com.universal.messenger.model.TextFramePayload
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.model.UiFramePayload
import com.universal.messenger.network.GatewayAuthProvider
import com.universal.messenger.network.GatewayHttpClientFactory
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.StreamSourceMode
import com.universal.messenger.prefs.GatewayPreferences
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

class AgentRetryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val messageId = inputData.getInt(KEY_MESSAGE_ID, 0).takeIf { it > 0 } ?: return Result.failure()
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        val database = Room.databaseBuilder(
            applicationContext,
            UniversalMessengerDatabase::class.java,
            "universal_messenger.db"
        ).addMigrations(*UniversalMessengerDatabase.ALL_MIGRATIONS).build()
        val dao = database.chatDao()
        val message = dao.getMessageById(messageId) ?: return Result.success()
        val prompt = message.textContent?.trim().orEmpty()
        if (message.senderType != "USER" || prompt.isBlank()) return Result.failure()

        val preferences = GatewayPreferences(applicationContext)
        val baseUrl = preferences.gatewayBaseUrlOverride.first() ?: BuildConfig.AWWAL_GATEWAY_URL
        val apiKey = preferences.gatewayApiKeyOverride.first() ?: BuildConfig.AWWAL_GATEWAY_API_KEY
        val authProvider = GatewayAuthProvider(apiKey)
        val endpoints = StreamProcessor.gatewayEndpoints(baseUrl)
        val streamProcessor = StreamProcessor(
            client = GatewayHttpClientFactory.create(json, apiKey, authProvider),
            json = json,
            streamMode = StreamSourceMode.GATEWAY_STRICT,
            gatewayUrl = endpoints.streamUrl,
            agentsUrl = endpoints.agentsUrl,
            actionUrl = endpoints.actionUrl,
            vaultBaseUrl = endpoints.vaultBaseUrl
        )
        val now = System.currentTimeMillis()
        dao.updateMessageDeliveryStatus(messageId, "sending", now)
        dao.clearThoughtsForSession(message.agentId, message.sessionId)

        val streamBuffer = StringBuilder()
        return try {
            streamProcessor.streamAgentEvents(prompt, message.agentId, message.sessionId).collect { frame ->
                when (frame.type) {
                    FrameType.TEXT_FRAME -> {
                        val payload = json.decodeFromJsonElement<TextFramePayload>(frame.payload)
                        if (streamBuffer.isNotEmpty()) streamBuffer.append(' ')
                        streamBuffer.append(payload.text)
                    }
                    FrameType.THOUGHT_FRAME -> {
                        val payload = json.decodeFromJsonElement<ThoughtFramePayload>(frame.payload)
                        dao.insertThought(
                            ThoughtEntity(
                                agentId = message.agentId,
                                sessionId = message.sessionId,
                                state = payload.state,
                                activity = payload.activity,
                                thought = payload.thought,
                                connector = payload.connector,
                                timestamp = System.currentTimeMillis()
                            )
                        )
                    }
                    FrameType.UI_FRAME -> {
                        val payload = json.decodeFromJsonElement<UiFramePayload>(frame.payload)
                        dao.insertMessage(
                            ChatMessageEntity(
                                agentId = message.agentId,
                                sessionId = message.sessionId,
                                senderType = "UI",
                                textContent = null,
                                cardId = payload.cardId,
                                cardSchema = payload.schema.toString(),
                                timestamp = System.currentTimeMillis()
                            )
                        )
                    }
                    FrameType.ACTION_FRAME -> Unit
                }
            }
            val finalText = streamBuffer.toString().trim()
            if (finalText.isNotEmpty()) {
                dao.insertMessage(
                    ChatMessageEntity(
                        agentId = message.agentId,
                        sessionId = message.sessionId,
                        senderType = "AGENT",
                        textContent = finalText,
                        cardId = null,
                        cardSchema = null,
                        timestamp = System.currentTimeMillis()
                    )
                )
                dao.updateSessionSummary(message.agentId, message.sessionId, finalText, System.currentTimeMillis())
            }
            dao.updateMessageDeliveryStatus(messageId, "sent", System.currentTimeMillis())
            Result.success()
        } catch (error: Exception) {
            dao.updateMessageDeliveryStatus(messageId, "queued", System.currentTimeMillis(), retryIncrement = 1)
            Result.retry()
        }
    }

    companion object {
        private const val KEY_MESSAGE_ID = "message_id"

        fun enqueue(context: Context, messageId: Int) {
            if (messageId <= 0) return
            val request = OneTimeWorkRequestBuilder<AgentRetryWorker>()
                .setInputData(workDataOf(KEY_MESSAGE_ID to messageId))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "awwal_retry_message_$messageId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
