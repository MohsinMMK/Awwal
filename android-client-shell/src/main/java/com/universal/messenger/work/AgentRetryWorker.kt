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
import com.universal.messenger.conversations.ActiveGatewayResolver
import com.universal.messenger.conversations.ConversationKey
import com.universal.messenger.conversations.ConversationSurfaces
import com.universal.messenger.conversations.ConversationVisibility
import com.universal.messenger.db.ChatMessageEntity
import com.universal.messenger.db.AgentRunEntity
import com.universal.messenger.db.ThoughtEntity
import com.universal.messenger.model.FrameType
import com.universal.messenger.model.ActionFramePayload
import com.universal.messenger.model.isApprovalRequest
import com.universal.messenger.model.TextFramePayload
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.model.UiFramePayload
import com.universal.messenger.model.upsertRunStep
import com.universal.messenger.network.GatewayAuthProvider
import com.universal.messenger.network.GatewayConnectionIdentity
import com.universal.messenger.network.GatewayHttpClientFactory
import com.universal.messenger.network.ConnectivityObserver
import com.universal.messenger.network.GatewayHttpFailure
import com.universal.messenger.network.GatewayStreamEvent
import com.universal.messenger.R
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import com.universal.messenger.network.GatewayUrlPolicy
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.isStreamRequestAlreadyHandled
import com.universal.messenger.notifications.AwwalNotificationCenter
import com.universal.messenger.prefs.GatewayCooldown
import com.universal.messenger.prefs.GatewayCooldownSource
import com.universal.messenger.prefs.GatewayCooldownStore
import com.universal.messenger.prefs.GatewayPreferences
import com.universal.messenger.updater.UpdatePreferences
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.encodeToString
import com.universal.messenger.viewmodel.actionFrameToPendingApproval
import com.universal.messenger.viewmodel.toApprovalRunStep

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

        // T4: shared with the notification receiver, widget and shortcut publisher.
        val gatewayResolver = ActiveGatewayResolver(preferences.connectionConfig)
        suspend fun currentGatewayConfig(): Pair<String?, String?> {
            val active = gatewayResolver.current()
            return active?.normalizedBaseUrl to active?.configId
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

        // T4-F1/F3: conversation notifications and widget refresh after Room writes. Best effort:
        // a surface failure never changes the delivery result.
        val surfaces = AwwalApplication.conversationSurfacesOrNull(applicationContext)
        val surfaceKey = ConversationKey.orNull(expectedConfigId, message.agentId, message.sessionId)
        suspend fun reportSurface(event: suspend (ConversationSurfaces, ConversationKey) -> Unit) {
            val key = surfaceKey ?: return
            val coordinator = surfaces ?: return
            try {
                event(coordinator, key)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Surfaces are best effort.
            }
        }
        suspend fun reportAgentReply(response: ChatMessageEntity?, completed: Boolean) {
            val text = response?.textContent ?: return
            if (!completed) return
            reportSurface { coordinator, key ->
                if (ConversationVisibility.isVisible(key)) {
                    dao.markSessionRead(key.gatewayConfigId, key.agentId, key.sessionId, response.timestamp)
                } else {
                    val (agentName, title) = coordinator.labels(key)
                    coordinator.onAgentReply(key, agentName, title, text, response.timestamp)
                }
            }
        }
        suspend fun reportApproval(approvalTitle: String, timestamp: Long) {
            reportSurface { coordinator, key ->
                if (!ConversationVisibility.isVisible(key)) {
                    val (agentName, title) = coordinator.labels(key)
                    coordinator.onApprovalRequested(key, agentName, title, approvalTitle, timestamp)
                }
            }
        }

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
        val ordinaryClient = GatewayHttpClientFactory.create(
                json = json,
                gatewayApiKey = apiKey,
                gatewayBaseUrl = normalizedBaseUrl,
                authProvider = authProvider
            )
        val workerStreamClient = if (message.deliveryStatus == "accepted") {
            ordinaryClient
        } else {
            GatewayHttpClientFactory.createStreaming(
                json = json,
                gatewayApiKey = apiKey,
                gatewayBaseUrl = normalizedBaseUrl,
                authProvider = authProvider
            )
        }
        try {
        val streamProcessor = StreamProcessor(
            client = ordinaryClient,
            streamClient = workerStreamClient,
            json = json,
            gatewayUrl = endpoints.streamUrl,
            agentsUrl = endpoints.agentsUrl,
            actionUrl = endpoints.actionUrl,
            vaultBaseUrl = endpoints.vaultBaseUrl,
            setupClient = ordinaryClient
        )
        if (!isExpectedGatewayCurrent()) return markGatewayChanged()
        val existingRun = dao.getAgentRunForMessage(messageId, expectedConfigId)

        suspend fun recoverAcceptedRun(run: AgentRunEntity, claimUpdatedAt: Long): Result {
            val acceptedRunId = run.runId ?: return Result.success()
            dao.updateAgentRunProgress(
                run.localRunId,
                acceptedRunId,
                "RECONNECTING",
                "Reconnecting to Hermes run",
                run.activityStepsJson,
                run.partialResponse,
                null,
                System.currentTimeMillis()
            )
            val deadline = System.currentTimeMillis() + RECOVERY_WINDOW_MILLIS
            var pollDelay = RECOVERY_INITIAL_POLL_MILLIS
            while (System.currentTimeMillis() < deadline) {
                kotlinx.coroutines.delay(pollDelay)
                if (!isExpectedGatewayCurrent()) return markGatewayChanged(claimUpdatedAt)
                val status = try {
                    streamProcessor.getAgentRunStatus(acceptedRunId, message.agentId)
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
                val normalizedStatus = status?.status?.lowercase()
                val terminal = status?.terminal == true || normalizedStatus in setOf(
                    "completed", "succeeded", "success", "failed", "cancelled", "canceled", "stopped"
                )
                if (terminal && normalizedStatus != null) {
                    val finalTimestamp = System.currentTimeMillis()
                    if (normalizedStatus in setOf("completed", "succeeded", "success")) {
                        val finalText = status.output?.takeIf { it.isNotBlank() } ?: run.partialResponse.trim()
                        val response = finalText.takeIf { it.isNotBlank() }?.let {
                            ChatMessageEntity(
                                gatewayConfigId = expectedConfigId,
                                agentId = message.agentId,
                                sessionId = message.sessionId,
                                senderType = "AGENT",
                                textContent = it,
                                cardId = null,
                                cardSchema = null,
                                timestamp = finalTimestamp
                            )
                        }
                        val completed = dao.completeMessageWithResponse(
                            expectedConfigId,
                            messageId,
                            claimUpdatedAt,
                            response,
                            message.agentId,
                            message.sessionId,
                            finalText,
                            finalTimestamp,
                            run.localRunId
                        )
                        reportAgentReply(response, completed)
                    } else {
                        val phase = if (normalizedStatus == "failed") "FAILED" else "STOPPED"
                        dao.finishAgentRunWithoutResponse(
                            localRunId = run.localRunId,
                            gatewayConfigId = expectedConfigId,
                            messageId = messageId,
                            deliveryClaimUpdatedAt = claimUpdatedAt,
                            terminalPhase = phase,
                            partialResponse = run.partialResponse,
                            terminalError = status.error,
                            timestamp = finalTimestamp
                        )
                    }
                    return Result.success()
                }
                if (deadline - System.currentTimeMillis() < RECOVERY_BACKOFF_AFTER_MILLIS) {
                    pollDelay = RECOVERY_BACKOFF_POLL_MILLIS
                }
            }
            return Result.retry()
        }

        if (message.deliveryStatus == "accepted") {
            return if (
                existingRun?.runId != null &&
                existingRun.phase in setOf("RUNNING", "WAITING_APPROVAL", "RECONNECTING")
            ) {
                recoverAcceptedRun(existingRun, message.deliveryUpdatedAt)
            } else {
                Result.success()
            }
        }
        if (UpdatePreferences(applicationContext).blocksNewRuns(BuildConfig.VERSION_CODE)) {
            return Result.retry()
        }
        // T6-F2: never send earlier than the gateway's Retry-After. WorkManager backoff is per
        // request, so the shared cooldown gates here, before any claim or network use.
        val cooldownStore = GatewayCooldownStore(applicationContext)
        if (
            cooldownGate(cooldownStore, expectedConfigId, System.currentTimeMillis()) ==
            CooldownGateDecision.Retry
        ) {
            return Result.retry()
        }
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
        val runSteps = mutableListOf<ThoughtFramePayload>()
        var claimUpdatedAt = claimTimestamp
        var upstreamRunId: String? = null
        var terminalRunPhase: String? = null
        var terminalRunError: String? = null
        // The phase last written to Room, kept on reconnect writes so a pending approval survives.
        var persistedPhase = "RUNNING"
        var lastTextPersistedAt = 0L
        val localRunId = existingRun?.localRunId ?: message.clientRequestId.ifBlank { java.util.UUID.randomUUID().toString() }
        if (existingRun == null) {
            dao.insertAgentRun(
                AgentRunEntity(
                    localRunId = localRunId,
                    clientRequestId = message.clientRequestId.ifBlank { localRunId },
                    messageId = messageId,
                    gatewayConfigId = expectedConfigId,
                    agentId = message.agentId,
                    sessionId = message.sessionId,
                    phase = "SUBMITTING",
                    startedAt = claimTimestamp,
                    updatedAt = claimTimestamp,
                    currentActivity = "Submitting to agent"
                )
            )
        } else {
            dao.restartAgentRun(localRunId, claimTimestamp)
        }
        suspend fun acceptUpstreamRun(candidateRunId: String?, activity: String) {
            val normalizedRunId = candidateRunId?.trim().orEmpty()
            if (normalizedRunId.isBlank() || upstreamRunId != null) return
            val acceptedAt = System.currentTimeMillis()
            val accepted = dao.acceptAgentRun(
                localRunId = localRunId,
                upstreamRunId = normalizedRunId,
                messageId = messageId,
                gatewayConfigId = expectedConfigId,
                deliveryClaimUpdatedAt = claimUpdatedAt,
                acceptedAt = acceptedAt,
                currentActivity = activity,
                activityStepsJson = json.encodeToString(runSteps),
                partialResponse = streamBuffer.toString()
            )
            if (!accepted) throw DeliverySupersededException()
            claimUpdatedAt = acceptedAt
            upstreamRunId = normalizedRunId
        }
        return try {
            if (!isExpectedGatewayCurrent()) return markGatewayChanged(claimUpdatedAt)
            streamProcessor.streamAgentEventsResumable(
                prompt,
                message.agentId,
                message.sessionId,
                clientRequestId = message.clientRequestId,
                connectivity = AwwalApplication.connectivityObserverOrNull(applicationContext)
                    ?: ConnectivityObserver.AlwaysOnline
            )
                .onEach { event ->
                    // T6-F1: surface live reconnects through the Room-backed run activity row.
                    if (
                        event is GatewayStreamEvent.Reconnecting ||
                        event == GatewayStreamEvent.WaitingForNetwork
                    ) {
                        // A resume replays only frames after Last-Event-ID, so the approval frame
                        // is never re-sent: keep WAITING_APPROVAL (and its card) across the drop.
                        dao.updateAgentRunProgress(
                            localRunId = localRunId,
                            runId = upstreamRunId,
                            phase = reconnectPhase(persistedPhase),
                            currentActivity = applicationContext.getString(R.string.run_live_reconnecting),
                            activityStepsJson = json.encodeToString(runSteps),
                            partialResponse = streamBuffer.toString(),
                            terminalError = null,
                            updatedAt = System.currentTimeMillis()
                        )
                    }
                }
                .filterIsInstance<GatewayStreamEvent.Frame>()
                .map { it.frame }
                .collect { frame ->
                when (frame.type) {
                    FrameType.TEXT_FRAME -> {
                        val payload = json.decodeFromJsonElement<TextFramePayload>(frame.payload)
                        streamBuffer.append(payload.text)
                        acceptUpstreamRun(payload.runId, "Hermes is responding")
                        // Each write carries the whole reply, so limit it like the chat screen does.
                        // Thought, terminal, failure and cancel paths always write the full buffer.
                        val now = System.currentTimeMillis()
                        if (persistedPhase != "RUNNING" || now - lastTextPersistedAt >= TEXT_PERSIST_INTERVAL_MILLIS) {
                            persistedPhase = "RUNNING"
                            lastTextPersistedAt = now
                            dao.updateAgentRunProgress(
                                localRunId = localRunId,
                                runId = upstreamRunId,
                                phase = "RUNNING",
                                currentActivity = "Hermes is responding",
                                activityStepsJson = json.encodeToString(runSteps),
                                partialResponse = streamBuffer.toString(),
                                terminalError = null,
                                updatedAt = now
                            )
                        }
                    }
                    FrameType.THOUGHT_FRAME -> {
                        if (!isExpectedGatewayCurrent()) throw GatewayChangedException()
                        if (!dao.isMessageClaimActive(messageId, expectedConfigId, claimUpdatedAt)) {
                            throw DeliverySupersededException()
                        }
                        val payload = json.decodeFromJsonElement<ThoughtFramePayload>(frame.payload)
                        val persistedStep = payload.copy(
                            timestampMillis = payload.timestampMillis ?: System.currentTimeMillis()
                        )
                        runSteps.upsertRunStep(persistedStep)
                        acceptUpstreamRun(payload.runId, payload.activity)
                        terminalRunPhase = when (payload.state) {
                            "SUCCESS" -> "COMPLETED"
                            "FAILED" -> "FAILED"
                            "CANCELLED" -> "STOPPED"
                            else -> terminalRunPhase
                        }
                        if (payload.state == "FAILED") terminalRunError = payload.thought
                        persistedPhase = if (payload.state == "WAITING_APPROVAL") "WAITING_APPROVAL" else "RUNNING"
                        dao.updateAgentRunProgress(
                            localRunId = localRunId,
                            runId = upstreamRunId,
                            phase = persistedPhase,
                            currentActivity = payload.activity,
                            activityStepsJson = json.encodeToString(runSteps),
                            partialResponse = streamBuffer.toString(),
                            terminalError = null,
                            updatedAt = System.currentTimeMillis()
                        )
                        dao.insertThought(
                            ThoughtEntity(
                                gatewayConfigId = expectedConfigId,
                                agentId = message.agentId,
                                sessionId = message.sessionId,
                                state = payload.state,
                                activity = payload.activity,
                                thought = payload.thought,
                                connector = payload.connector,
                                category = payload.category,
                                runId = payload.runId,
                                eventId = payload.eventId,
                                toolName = payload.toolName,
                                status = payload.status,
                                durationMs = payload.durationMs,
                                timestamp = System.currentTimeMillis()
                            )
                        )
                    }
                    FrameType.UI_FRAME -> {
                        if (!isExpectedGatewayCurrent()) throw GatewayChangedException()
                        if (!dao.isMessageClaimActive(messageId, expectedConfigId, claimUpdatedAt)) {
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
                    FrameType.ACTION_FRAME -> {
                        if (!isExpectedGatewayCurrent()) throw GatewayChangedException()
                        if (!dao.isMessageClaimActive(messageId, expectedConfigId, claimUpdatedAt)) {
                            throw DeliverySupersededException()
                        }
                        val payload = json.decodeFromJsonElement<ActionFramePayload>(frame.payload)
                        if (payload.isApprovalRequest()) {
                            val timestamp = System.currentTimeMillis()
                            val pendingApproval = actionFrameToPendingApproval(
                                actionPayload = payload,
                                agentId = message.agentId,
                                sessionId = message.sessionId,
                                requestedAt = timestamp
                            )
                            acceptUpstreamRun(payload.runId, pendingApproval.title)
                            val approvalStep = pendingApproval.toApprovalRunStep(
                                runId = payload.runId ?: upstreamRunId,
                                timestamp = timestamp
                            )
                            runSteps.upsertRunStep(approvalStep)
                            persistedPhase = "WAITING_APPROVAL"
                            dao.updateAgentRunProgress(
                                localRunId = localRunId,
                                runId = upstreamRunId,
                                phase = "WAITING_APPROVAL",
                                currentActivity = pendingApproval.title,
                                activityStepsJson = json.encodeToString(runSteps),
                                partialResponse = streamBuffer.toString(),
                                terminalError = null,
                                updatedAt = timestamp
                            )
                            dao.insertThought(
                                ThoughtEntity(
                                    gatewayConfigId = expectedConfigId,
                                    agentId = message.agentId,
                                    sessionId = message.sessionId,
                                    state = approvalStep.state,
                                    activity = approvalStep.activity,
                                    thought = approvalStep.thought,
                                    connector = approvalStep.connector,
                                    category = approvalStep.category,
                                    runId = approvalStep.runId,
                                    eventId = approvalStep.eventId,
                                    toolName = approvalStep.toolName,
                                    status = approvalStep.status,
                                    durationMs = approvalStep.durationMs,
                                    timestamp = timestamp
                                )
                            )
                            reportApproval(pendingApproval.title, timestamp)
                        }
                    }
                }
            }
            if (upstreamRunId != null && terminalRunPhase == null) {
                error("Hermes event stream ended before the run reached a terminal state.")
            }
            if (!isExpectedGatewayCurrent()) return markGatewayChanged(claimUpdatedAt)
            if (!dao.isMessageClaimActive(messageId, expectedConfigId, claimUpdatedAt)) return Result.success()
            val finalText = streamBuffer.toString().trim()
            val finalTimestamp = System.currentTimeMillis()
            if (terminalRunPhase == "FAILED" || terminalRunPhase == "STOPPED") {
                dao.finishAgentRunWithoutResponse(
                    localRunId = localRunId,
                    gatewayConfigId = expectedConfigId,
                    messageId = messageId,
                    deliveryClaimUpdatedAt = claimUpdatedAt,
                    terminalPhase = terminalRunPhase!!,
                    partialResponse = finalText,
                    terminalError = terminalRunError,
                    timestamp = finalTimestamp
                )
                return Result.success()
            }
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
            if (!isExpectedGatewayCurrent()) return markGatewayChanged(claimUpdatedAt)
            val completed = dao.completeMessageWithResponse(
                gatewayConfigId = expectedConfigId,
                messageId = messageId,
                deliveryClaimUpdatedAt = claimUpdatedAt,
                response = response,
                agentId = message.agentId,
                sessionId = message.sessionId,
                summary = finalText,
                timestamp = finalTimestamp,
                localRunId = localRunId
            )
            reportAgentReply(response, completed)
            Result.success()
        } catch (error: CancellationException) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                if (upstreamRunId == null) {
                    dao.releaseRetryClaim(
                        messageId = messageId,
                        gatewayConfigId = expectedConfigId,
                        claimedAt = claimUpdatedAt,
                        timestamp = System.currentTimeMillis()
                    )
                } else {
                    dao.updateAgentRunProgress(
                        localRunId,
                        upstreamRunId,
                        "RECONNECTING",
                        "Reconnecting to Hermes run",
                        json.encodeToString(runSteps),
                        streamBuffer.toString(),
                        null,
                        System.currentTimeMillis()
                    )
                }
            }
            throw error
        } catch (_: GatewayChangedException) {
            markGatewayChanged(claimUpdatedAt)
        } catch (_: DeliverySupersededException) {
            Result.success()
        } catch (error: Exception) {
            if (!isExpectedGatewayCurrent()) return markGatewayChanged(claimUpdatedAt)
            val acceptedRunId = upstreamRunId
            if (acceptedRunId != null) {
                val persistedRun = dao.getAgentRunForMessage(messageId, expectedConfigId)
                    ?: return Result.success()
                return recoverAcceptedRun(
                    persistedRun.copy(
                        runId = acceptedRunId,
                        partialResponse = streamBuffer.toString()
                    ),
                    claimUpdatedAt
                )
            }
            if (error.isStreamRequestAlreadyHandled()) {
                // T6-F1: T1 answered the fresh POST 204 gap/expired, so it already ran this
                // clientRequestId. A retry would get the same 204 until the tombstone expires and
                // then run the prompt a second time; record delivery and leave the reply to history.
                dao.finishAgentRunWithoutResponse(
                    localRunId = localRunId,
                    gatewayConfigId = expectedConfigId,
                    messageId = messageId,
                    deliveryClaimUpdatedAt = claimUpdatedAt,
                    terminalPhase = "FAILED",
                    partialResponse = streamBuffer.toString(),
                    terminalError = applicationContext.getString(R.string.stream_request_already_handled),
                    timestamp = System.currentTimeMillis()
                )
                return Result.success()
            }
            val httpFailure = GatewayHttpFailure.from(error)
            if (
                httpFailure is GatewayHttpFailure.Other && httpFailure.status == 422 &&
                GatewayHttpFailure.errorCode(error) == GatewayHttpFailure.CLIENT_REQUEST_ID_CONFLICT
            ) {
                // T1: same clientRequestId with a different prompt; never resend automatically.
                val now = System.currentTimeMillis()
                dao.markAgentRunTerminal(localRunId, "FAILED", streamBuffer.toString(), error.message, now)
                dao.updateMessageDeliveryStatus(messageId, expectedConfigId, "failed", now)
                return Result.success()
            }
            val serverWaitMillis = when (httpFailure) {
                is GatewayHttpFailure.RateLimited -> httpFailure.retryAfterMillis
                is GatewayHttpFailure.Unavailable -> httpFailure.retryAfterMillis
                else -> null
            }?.takeIf { it > 0L }
            if (serverWaitMillis != null) {
                val now = System.currentTimeMillis()
                cooldownStore.record(
                    expectedConfigId,
                    GatewayCooldown(
                        untilEpochMillis = now + serverWaitMillis,
                        reason = if (httpFailure is GatewayHttpFailure.RateLimited) {
                            GatewayCooldown.Reason.RATE_LIMITED
                        } else {
                            GatewayCooldown.Reason.UNAVAILABLE
                        },
                        policy = (httpFailure as? GatewayHttpFailure.RateLimited)?.policy,
                        startedAtEpochMillis = now
                    )
                )
            }
            val failureTimestamp = System.currentTimeMillis()
            val requeued = dao.failAgentRunAndRequeue(
                localRunId = localRunId,
                gatewayConfigId = expectedConfigId,
                messageId = messageId,
                deliveryClaimUpdatedAt = claimUpdatedAt,
                partialResponse = streamBuffer.toString(),
                terminalError = error.message,
                timestamp = failureTimestamp
            )
            if (requeued) {
                // A rate-limited send already showed the queued notice; do not post another.
                if (serverWaitMillis == null) {
                    AwwalNotificationCenter.from(applicationContext).notifyRetryScheduled(1)
                }
                Result.retry()
            } else {
                Result.success()
            }
        }
        } finally {
            if (workerStreamClient !== ordinaryClient) workerStreamClient.close()
            ordinaryClient.close()
            surfaces?.refreshSurfaces()
        }
    }

    companion object {
        private const val TEXT_PERSIST_INTERVAL_MILLIS = 250L
        private const val KEY_MESSAGE_ID = "message_id"
        private const val KEY_GATEWAY_BASE_URL = "gateway_base_url"
        private const val KEY_GATEWAY_CONFIG_ID = "gateway_config_id"
        private const val RETRY_TAG = "awwal_gateway_retry"
        private const val RETRY_LEASE_TIMEOUT_MILLIS = 10 * 60 * 1_000L
        private const val RECOVERY_INITIAL_POLL_MILLIS = 2_000L
        private const val RECOVERY_BACKOFF_POLL_MILLIS = 5_000L
        private const val RECOVERY_BACKOFF_AFTER_MILLIS = 4 * 60 * 1_000L
        private const val RECOVERY_WINDOW_MILLIS = 5 * 60 * 1_000L

        /** In-worker wait limit; longer cooldowns return `Result.retry()` without a claim. */
        internal const val MAX_IN_WORKER_COOLDOWN_MILLIS = 60_000L

        fun enqueue(
            context: Context,
            messageId: Int,
            gatewayBaseUrl: String,
            gatewayConfigId: String,
            initialDelayMillis: Long = 0L
        ) {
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
                .apply {
                    if (initialDelayMillis > 0L) {
                        setInitialDelay(
                            initialDelayMillis.coerceAtMost(RetryAfterMaxMillis),
                            TimeUnit.MILLISECONDS
                        )
                    }
                }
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

private const val RetryAfterMaxMillis = com.universal.messenger.network.RetryAfter.MAX_HONORED_MILLIS

/** The phase a reconnect write keeps: a pending approval stays pending, anything else is RUNNING. */
internal fun reconnectPhase(persistedPhase: String): String =
    if (persistedPhase == "WAITING_APPROVAL") "WAITING_APPROVAL" else "RUNNING"

internal enum class CooldownGateDecision { Proceed, Retry }

/**
 * Bridges a server `Retry-After` with WorkManager's per-request backoff
 * (https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work):
 * no cooldown proceeds; a short one (<= 60 s) waits in-worker, well inside the 10-minute
 * ListenableWorker limit; a longer one returns [CooldownGateDecision.Retry] so WorkManager
 * reschedules with its exponential backoff and no claim or network is used.
 */
internal suspend fun cooldownGate(
    store: GatewayCooldownSource,
    gatewayConfigId: String,
    nowMillis: Long,
    sleep: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    jitterMillis: Long = kotlin.random.Random.nextLong(0L, 1_000L)
): CooldownGateDecision {
    val cooldown = store.current(gatewayConfigId, nowMillis) ?: return CooldownGateDecision.Proceed
    val remaining = cooldown.remainingMillis(nowMillis)
    if (remaining <= 0L) return CooldownGateDecision.Proceed
    if (remaining > AgentRetryWorker.MAX_IN_WORKER_COOLDOWN_MILLIS) return CooldownGateDecision.Retry
    sleep(remaining + jitterMillis)
    return CooldownGateDecision.Proceed
}

private class GatewayChangedException : Exception()
private class DeliverySupersededException : Exception()
