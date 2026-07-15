package com.universal.messenger.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import com.universal.messenger.AwwalApplication
import com.universal.messenger.BuildConfig
import com.universal.messenger.db.ChatMessageEntity
import com.universal.messenger.db.ThoughtEntity
import com.universal.messenger.model.FrameType
import com.universal.messenger.model.TextFramePayload
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.model.UiFramePayload
import com.universal.messenger.network.GatewayAuthProvider
import com.universal.messenger.network.GatewayConnectionIdentity
import com.universal.messenger.network.GatewayHttpClientFactory
import com.universal.messenger.network.GatewayUrlPolicy
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.StreamSourceMode
import com.universal.messenger.notifications.AwwalNotificationCenter
import com.universal.messenger.prefs.GatewayPreferences
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement

class AgentRetryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val messageId = inputData.getInt(KEY_MESSAGE_ID, 0).takeIf { it > 0 } ?: return Result.failure()
        val database = AwwalApplication.databaseOrNull(applicationContext)
            ?: return Result.failure()
        val dao = database.chatDao()

        val json = Json { ignoreUnknownKeys = true; isLenient = true }
        val preferences = GatewayPreferences(applicationContext)
        val expectedBaseUrl = inputData.getString(KEY_GATEWAY_BASE_URL)
        val expectedConfigId = inputData.getString(KEY_GATEWAY_CONFIG_ID)
            ?.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
            ?: return Result.failure()

        suspend fun currentGatewayConfig(): Pair<String?, String?> {
            val config = preferences.connectionConfig.first()
            val baseUrl = config.baseUrlOverride ?: BuildConfig.AWWAL_GATEWAY_URL
            val apiKey = when {
                config.apiKeyOverride != null -> config.apiKeyOverride
                config.baseUrlOverride == null -> BuildConfig.AWWAL_GATEWAY_API_KEY
                else -> ""
            }
            val normalizedBaseUrl = GatewayUrlPolicy.normalizeBaseUrl(baseUrl)
            val configId = normalizedBaseUrl?.let {
                config.gatewayId?.let(GatewayConnectionIdentity::id)
                    ?: GatewayConnectionIdentity.legacyId(it, apiKey)
            }
            return normalizedBaseUrl to configId
        }

        suspend fun isExpectedGatewayCurrent(): Boolean {
            val (currentBaseUrl, currentConfigId) = currentGatewayConfig()
            return currentBaseUrl != null &&
                expectedBaseUrl == currentBaseUrl &&
                expectedConfigId == currentConfigId
        }

        if (isExpectedGatewayCurrent()) {
            dao.adoptLegacyData(expectedConfigId)
        }
        val message = dao.getMessageById(messageId, expectedConfigId) ?: return Result.success()
        val prompt = message.textContent?.trim().orEmpty()
        if (message.senderType != "USER" || prompt.isBlank()) return Result.failure()

        suspend fun markGatewayChanged(claimedAt: Long? = null): Result {
            val updated = if (claimedAt == null) {
                dao.markMessageGatewayChanged(messageId, expectedConfigId)
            } else {
                dao.markClaimGatewayChanged(
                    messageId = messageId,
                    gatewayConfigId = expectedConfigId,
                    claimedAt = claimedAt,
                    timestamp = System.currentTimeMillis()
                )
            }
            if (updated == 1) {
                AwwalNotificationCenter.from(applicationContext).notifyMessageFailed(
                    agentName = message.agentId,
                    preview = "Gateway changed. Review this message before retrying."
                )
            }
            return Result.success()
        }

        if (!isExpectedGatewayCurrent()) return markGatewayChanged()
        val config = preferences.connectionConfig.first()
        val baseUrl = config.baseUrlOverride ?: BuildConfig.AWWAL_GATEWAY_URL
        val apiKey = when {
            config.apiKeyOverride != null -> config.apiKeyOverride
            config.baseUrlOverride == null -> BuildConfig.AWWAL_GATEWAY_API_KEY
            else -> ""
        }
        val normalizedBaseUrl = GatewayUrlPolicy.normalizeBaseUrl(baseUrl)
            ?: return markGatewayChanged()
        val authProvider = GatewayAuthProvider(apiKey, normalizedBaseUrl)
        val endpoints = StreamProcessor.gatewayEndpoints(normalizedBaseUrl)
        val streamProcessor = StreamProcessor(
            client = GatewayHttpClientFactory.create(
                json = json,
                gatewayApiKey = apiKey,
                gatewayBaseUrl = normalizedBaseUrl,
                authProvider = authProvider
            ),
            json = json,
            streamMode = StreamSourceMode.GATEWAY_STRICT,
            gatewayUrl = endpoints.streamUrl,
            agentsUrl = endpoints.agentsUrl,
            actionUrl = endpoints.actionUrl,
            vaultBaseUrl = endpoints.vaultBaseUrl
        )
        if (!isExpectedGatewayCurrent()) return markGatewayChanged()
        val claimTimestamp = System.currentTimeMillis()
        if (
            dao.claimMessageForRetry(
                messageId = messageId,
                gatewayConfigId = expectedConfigId,
                timestamp = claimTimestamp,
                staleBefore = claimTimestamp - RETRY_LEASE_TIMEOUT_MILLIS
            ) != 1
        ) {
            return if (
                dao.getMessageById(messageId, expectedConfigId)?.deliveryStatus == "sending"
            ) Result.retry() else Result.success()
        }
        val streamBuffer = StringBuilder()
        return try {
            if (!isExpectedGatewayCurrent()) return markGatewayChanged(claimTimestamp)
            dao.clearThoughtsForSession(expectedConfigId, message.agentId, message.sessionId)
            streamProcessor.streamAgentEvents(prompt, message.agentId, message.sessionId).collect { frame ->
                when (frame.type) {
                    FrameType.TEXT_FRAME -> {
                        val payload = json.decodeFromJsonElement<TextFramePayload>(frame.payload)
                        streamBuffer.append(payload.text)
                    }
                    FrameType.THOUGHT_FRAME -> {
                        if (!isExpectedGatewayCurrent()) throw GatewayChangedException()
                        if (!dao.isMessageClaimActive(messageId, expectedConfigId, claimTimestamp)) {
                            throw DeliverySupersededException()
                        }
                        val payload = json.decodeFromJsonElement<ThoughtFramePayload>(frame.payload)
                        dao.insertThought(
                            ThoughtEntity(
                                gatewayConfigId = expectedConfigId,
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
                        if (!isExpectedGatewayCurrent()) throw GatewayChangedException()
                        if (!dao.isMessageClaimActive(messageId, expectedConfigId, claimTimestamp)) {
                            throw DeliverySupersededException()
                        }
                        val payload = json.decodeFromJsonElement<UiFramePayload>(frame.payload)
                        dao.insertMessage(
                            ChatMessageEntity(
                                gatewayConfigId = expectedConfigId,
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
            if (!isExpectedGatewayCurrent()) return markGatewayChanged(claimTimestamp)
            if (!dao.isMessageClaimActive(messageId, expectedConfigId, claimTimestamp)) return Result.success()
            val finalText = streamBuffer.toString().trim()
            val finalTimestamp = System.currentTimeMillis()
            val response = finalText.takeIf { it.isNotEmpty() }?.let {
                ChatMessageEntity(
                    gatewayConfigId = expectedConfigId,
                    agentId = message.agentId,
                    sessionId = message.sessionId,
                    senderType = "AGENT",
                    textContent = finalText,
                    cardId = null,
                    cardSchema = null,
                    timestamp = finalTimestamp
                )
            }
            if (!isExpectedGatewayCurrent()) return markGatewayChanged(claimTimestamp)
            dao.completeMessageWithResponse(
                gatewayConfigId = expectedConfigId,
                messageId = messageId,
                deliveryClaimUpdatedAt = claimTimestamp,
                response = response,
                agentId = message.agentId,
                sessionId = message.sessionId,
                summary = finalText,
                timestamp = finalTimestamp
            )
            Result.success()
        } catch (error: CancellationException) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                dao.releaseRetryClaim(
                    messageId = messageId,
                    gatewayConfigId = expectedConfigId,
                    claimedAt = claimTimestamp,
                    timestamp = System.currentTimeMillis()
                )
            }
            throw error
        } catch (_: GatewayChangedException) {
            markGatewayChanged(claimTimestamp)
        } catch (_: DeliverySupersededException) {
            Result.success()
        } catch (_: Exception) {
            if (!isExpectedGatewayCurrent()) return markGatewayChanged(claimTimestamp)
            val requeued = dao.requeueMessageAfterFailure(
                messageId = messageId,
                gatewayConfigId = expectedConfigId,
                claimedAt = claimTimestamp,
                timestamp = System.currentTimeMillis()
            )
            if (requeued == 1) {
                AwwalNotificationCenter.from(applicationContext).notifyRetryScheduled(1)
                Result.retry()
            } else {
                Result.success()
            }
        }
    }

    companion object {
        private const val KEY_MESSAGE_ID = "message_id"
        private const val KEY_GATEWAY_BASE_URL = "gateway_base_url"
        private const val KEY_GATEWAY_CONFIG_ID = "gateway_config_id"
        private const val RETRY_TAG = "awwal_gateway_retry"
        private const val RETRY_LEASE_TIMEOUT_MILLIS = 10 * 60 * 1_000L

        fun enqueue(context: Context, messageId: Int, gatewayBaseUrl: String, gatewayConfigId: String) {
            if (messageId <= 0) return
            val normalizedBaseUrl = GatewayUrlPolicy.normalizeBaseUrl(gatewayBaseUrl) ?: return
            if (!gatewayConfigId.matches(Regex("[a-f0-9]{64}"))) return
            val request = OneTimeWorkRequestBuilder<AgentRetryWorker>()
                .setInputData(
                    workDataOf(
                        KEY_MESSAGE_ID to messageId,
                        KEY_GATEWAY_BASE_URL to normalizedBaseUrl,
                        KEY_GATEWAY_CONFIG_ID to gatewayConfigId
                    )
                )
                .addTag(RETRY_TAG)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                retryWorkName(messageId),
                ExistingWorkPolicy.KEEP,
                request
            )
        }

        suspend fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelAllWorkByTag(RETRY_TAG).await()
        }

        suspend fun cancel(context: Context, messageId: Int) {
            if (messageId <= 0) return
            WorkManager.getInstance(context).cancelUniqueWork(retryWorkName(messageId)).await()
        }

        private fun retryWorkName(messageId: Int): String = "awwal_retry_message_$messageId"
    }
}

private class GatewayChangedException : Exception()
private class DeliverySupersededException : Exception()
