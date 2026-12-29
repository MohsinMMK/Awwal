package com.universal.messenger.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universal.messenger.db.*
import com.universal.messenger.model.*
import com.universal.messenger.network.AgentRunStatusDto
import com.universal.messenger.network.ConnectedAgentDto
import com.universal.messenger.network.ConnectionBundleParser
import com.universal.messenger.network.GatewayUrlPolicy
import com.universal.messenger.network.GatewayConnectionIdentity
import com.universal.messenger.network.GatewayCredentialBundle
import com.universal.messenger.network.GatewayHttpFailure
import com.universal.messenger.network.GatewayProbeResult
import com.universal.messenger.network.HermesSessionDto
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.isStreamRequestAlreadyHandled
import com.universal.messenger.prefs.GatewayPreferences
import com.universal.messenger.prefs.ComposerDraftPersistence
import com.universal.messenger.prefs.GatewayCooldownSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

class ChatViewModel(
    private val streamProcessor: StreamProcessor,
    private val gatewayAuthProvider: com.universal.messenger.network.GatewayAuthProvider,
    private val chatDao: ChatDao = NoOpChatDao,
    private val gatewayPreferences: GatewayPreferences? = null,
    private val defaultGatewayBaseUrl: String = "",
    private val defaultGatewayApiKey: String = "",
    private val retryScheduler: ((messageId: Int, gatewayBaseUrl: String, gatewayConfigId: String) -> Unit)? = null,
    private val retryWorkCanceller: (suspend (messageId: Int) -> Unit)? = null,
    private val onGatewayChanged: (suspend () -> Unit)? = null,
    private val deliveryNotifier: ((agentName: String, preview: String, queued: Boolean) -> Unit)? = null,
    private val composerDraftStore: ComposerDraftPersistence? = null,
    private val newRunBlockReason: () -> String? = { null },
    private val closeNetworkClients: () -> Unit = {},
    cooldownStore: GatewayCooldownSource? = null,
    private val connectionMessages: ConnectionMessages = ConnectionMessages.English,
    /** T3-F2: edit / rewind / regenerate copy (same pattern as [connectionMessages]). */
    private val editMessages: EditMessages = EditMessages.English,
    private val connectivityObserver: com.universal.messenger.network.ConnectivityObserver =
        com.universal.messenger.network.ConnectivityObserver.AlwaysOnline,
    /** T5-F3: phone-local aliases and default agent (single instance per process). */
    private val agentPreferencesStore: com.universal.messenger.prefs.AgentPreferencesStore? = null,
    /** T4: conversation notifications, shortcuts and widget (same pattern as [deliveryNotifier]). */
    private val surfaceEvents: com.universal.messenger.conversations.ConversationSurfaceEvents? = null,
    /** Where Room rows become UI models. The app passes `Dispatchers.Default` to keep that work off Main. */
    private val presentationContext: kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext
) : ViewModel() {

    override fun onCleared() {
        closeNetworkClients()
    }

    private val resolvedDefaultGatewayBaseUrl =
        GatewayUrlPolicy.normalizeBaseUrl(defaultGatewayBaseUrl)
            ?: GatewayUrlPolicy.normalizeBaseUrl(streamProcessor.currentGatewayBaseUrl())
            ?: "http://10.0.2.2:3000"

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var messageCollectionJob: kotlinx.coroutines.Job? = null
    private var runActivityCollectionJob: kotlinx.coroutines.Job? = null
    private var sessionCollectionJob: kotlinx.coroutines.Job? = null
    private var inboxCollectionJob: kotlinx.coroutines.Job? = null
    private var streamingJob: kotlinx.coroutines.Job? = null
    /** T3-F2: the in-flight rewind (edit in Rewind mode or regenerate); a second one is refused while it runs. */
    private var rewindJob: kotlinx.coroutines.Job? = null
    private var cancellationJob: kotlinx.coroutines.Job? = null
    private var completingRunId: Long? = null
    private var streamingRunId: Long = 0L
    private var activeConversationRevision: Long = 0L
    private var openChatRequest: Long = 0L
    private var hermesSyncJob: kotlinx.coroutines.Job? = null
    private var hermesSyncRevision: Long = -1L
    private var activeDeliveryMessageId: Int? = null
    private var activeDeliveryClaim: java.util.concurrent.atomic.AtomicLong? = null
    private var gatewayConfigRevision: Long = 0L
    /** T5-F3: successful agent removals in this ViewModel's lifetime; never reset on a gateway switch. */
    private var agentRemovalSerial: Int = 0
    private var installedGatewayBaseUrl: String = resolvedDefaultGatewayBaseUrl
    private var installedGatewayApiKey: String = defaultGatewayApiKey
    private var installedGatewayDeviceId: String? = null
    private var installedGatewayConfigId: String = GatewayConnectionIdentity.legacyId(
        resolvedDefaultGatewayBaseUrl,
        defaultGatewayApiKey
    )
    private var gatewayConfigurationReady: Boolean = gatewayPreferences == null
    private var gatewayTransitionInProgress: Boolean = false
    private var runtimeAgentIds: Set<String>? = if (gatewayPreferences != null) emptySet() else null
    private val connectionScopedJobs = java.util.Collections.synchronizedSet(
        mutableSetOf<kotlinx.coroutines.Job>()
    )
    private val gatewayInstallMutex = kotlinx.coroutines.sync.Mutex()
    private val gatewayConfigIdFlow = MutableStateFlow<String?>(
        installedGatewayConfigId.takeIf { gatewayPreferences == null }
    )
    private var setupRedemptionJob: kotlinx.coroutines.Job? = null
    private var setupAttemptGeneration: Long = 0L
    private var draftPersistenceJob: kotlinx.coroutines.Job? = null
    private var commandCompletionJob: kotlinx.coroutines.Job? = null
    private var nativeSessionPreparationJob: kotlinx.coroutines.Job? = null
    private var inboxRefreshJob: kotlinx.coroutines.Job? = null
    private var agentDetailsJob: kotlinx.coroutines.Job? = null
    private var systemStatusJob: kotlinx.coroutines.Job? = null
    /** T5-F3: set once the user opens a chat or switches agents; the default agent never overrides that. */
    private var conversationChosenByUser: Boolean = false
    private var agentPreferencesLoadedFor: String? = null
    private var defaultAgentAppliedFor: String? = null
    private var agentsRefreshJob: kotlinx.coroutines.Job? = null

    private val streamInteractor by lazy {
        ChatStreamInteractor(
            onSendMessage = { sendMessage(it.prompt, it.attachments) },
            onExecuteSlashCommand = { executeCommand(it.rawText, it.command, it.args) },
            onRequestActionApproval = { requestActionApproval(it.action, it.payload) },
            onExecuteUiAction = { dispatchAction(it.action, it.payload) },
            onApprovePendingAction = { approvePendingAction() },
            onRejectPendingAction = { rejectPendingAction() },
            onRetryMessage = { retryMessage(it.messageId) },
            onRetryRun = { retryRun(it.messageId) },
            onCheckRun = { checkRun(it.messageId) },
            onRetryFailedMessages = { retryFailedMessages() },
            onDeleteMessage = { deleteMessage(it.messageId) },
            onApplySharedContent = { applySharedContent(it.text, it.attachment, it.target) },
            onClearPendingShare = { clearPendingShare() },
            onUpdateComposerDraft = { updateComposerDraft(it.agentId, it.sessionId, it.text) },
            onCancelStreaming = { cancelStreaming() },
            onShowInlineMessage = { _uiState.update { state -> state.copy(error = it.message) } },
            onBeginEditMessage = { beginEditMessage(it.messageId) },
            onCancelEditMessage = { cancelEditMessage() },
            onSubmitEditedMessage = { submitEditedMessage(it.text) },
            onRegenerateResponse = { regenerateResponse(it.userMessageId, it.agentMessageId) }
        )
    }

    private val sessionInteractor by lazy {
        ChatSessionInteractor(
            onOpenChat = {
                conversationChosenByUser = true
                openChat(it.agentId, it.sessionId)
            },
            onStartNewSession = { startNewSession(it.agentId) },
            onRenameSession = { renameSession(it.agentId, it.sessionId, it.title) },
            onDeleteSession = { deleteSession(it.agentId, it.sessionId) },
            onSetInboxSearchQuery = { intent -> _uiState.update { it.copy(inboxSearchQuery = intent.query) } },
            onSetInboxFilter = { intent -> _uiState.update { it.copy(inboxFilter = intent.filter) } },
            onSetSessionPinned = { setSessionPinned(it.agentId, it.sessionId, it.pinned) },
            onSetSessionArchived = { setSessionArchived(it.agentId, it.sessionId, it.archived) },
            onOpenSessionPicker = { _uiState.update { it.copy(showSessionPicker = true) } },
            onDismissSessionPicker = { _uiState.update { it.copy(showSessionPicker = false) } },
            onRefreshInbox = { refreshInbox() },
            onConversationVisibilityChanged = { onConversationVisibilityChanged(it.agentId, it.sessionId) }
        )
    }

    private val agentInteractor by lazy {
        ChatAgentInteractor(
            onSwitchAgent = {
                conversationChosenByUser = true
                switchAgent(it.agentId)
            },
            onRegisterAgent = { registerAgent(it.name, it.endpoint, it.description) },
            onRefreshAgentHealth = { refreshAgentHealth(it.agentId) },
            onRemoveAgent = { removeAgent(it.agentId) },
            onOpenAgents = { _uiState.update { it.copy() } },
            onConnectHermesOneTap = { connectHermesOneTap() },
            onRefreshAgents = { refreshAgents() },
            onSetAgentAlias = { setAgentAlias(it.agentId, it.alias) },
            onSetDefaultAgent = { setDefaultAgent(it.agentId) },
            onLoadAgentDetails = { loadAgentDetails(it.agentId) },
            onDismissAgentDetails = {
                agentDetailsJob?.cancel()
                _uiState.update { it.copy(agentDetails = null) }
            }
        )
    }

    private val gatewayInteractor by lazy {
        ChatGatewayInteractor(
            onUpdateGatewayBaseUrl = { updateGatewayBaseUrl(it.baseUrl) },
            onUpdateGatewayApiKey = { updateGatewayApiKey(it.apiKey) },
            onUpdateGatewayCredentials = { updateGatewayCredentials(it.baseUrl, it.apiKey) },
            onResetGatewayBaseUrl = { resetGatewayBaseUrl() },
            onResetGatewayApiKey = { resetGatewayApiKey() },
            onRefreshGatewayConnectionStatus = { refreshGatewayConnectionStatus() },
            onRefreshAuditEvents = { refreshAuditEvents() },
            onRefreshDevices = { refreshDevices() },
            onRevokeDevice = { revokeDevice(it.deviceId) },
            onApplyConnectionBundle = { applyConnectionBundle(it.gatewayUrl, it.gatewayApiKey, it.agentId) },
            onApplyConnectionLink = { applyConnectionLink(it.rawLink) },
            onStageConnectionLink = { stageConnectionLink(it.rawLink) },
            onCompleteOnboarding = { completeOnboarding() },
            onShowOnboarding = {
                _uiState.update { it.copy(showOnboarding = true, setupEntryStep = 0) }
            },
            onShowConnectionSettings = {
                _uiState.update { it.copy(showOnboarding = true, setupEntryStep = 1) }
            },
            onRefreshSystemStatus = { refreshSystemStatus() },
            onDismissOnboarding = {
                invalidateSetupRedemption()
                _uiState.update {
                    it.copy(
                        showOnboarding = false,
                        pendingConnectionLink = null,
                        setupEntryStep = 0
                    )
                }
            }
        )
    }

    /** T6-F2: server-driven send cooldown (429/503 Retry-After, exhausted RateLimit quota). */
    private val sendCooldown = GatewayCooldownCoordinator(
        store = cooldownStore,
        scope = viewModelScope
    ) { cooldown -> _uiState.update { it.copy(sendCooldown = cooldown) } }

    /** T6-F1: transient live-stream reconnect state for the run activity row. */
    private val streamConnection by lazy {
        StreamConnectionCoordinator(
            scope = viewModelScope,
            publish = { live -> _uiState.update { it.copy(liveStreamConnection = live) } },
            onConnected = { connected ->
                // T6-F2 proactive pacing from the chat response's RateLimit field.
                sendCooldown.onChatResponseHeaders(connected.rateLimit, null)
            }
        )
    }

    /** Remaining server-requested wait for the installed gateway, for WorkManager initial delay. */
    internal fun sendCooldownRemainingMillis(): Long = sendCooldown.remainingMillis()

    /** T6-F2: the active send cooldown as seen by this process or the published UI state, whichever is longer. */
    private fun activeSendCooldownMillis(): Long = maxOf(
        sendCooldown.remainingMillis(),
        _uiState.value.sendCooldown?.remainingMillis ?: 0L
    )

    /** T6-F3: OS network + gateway probe → connection banner and one-shot recovery. */
    private val connectionStatus by lazy {
        ConnectionStatusCoordinator(
            connectivity = connectivityObserver,
            scope = viewModelScope,
            gatewayStatus = _uiState.map { it.gatewayConnectionStatus }.distinctUntilChanged(),
            gatewayHost = {
                runCatching { io.ktor.http.Url(installedGatewayBaseUrl).host }.getOrDefault("")
            },
            onNetworkRegained = {
                refreshGatewayConnectionStatus()
                if (gatewayConfigurationReady && !gatewayTransitionInProgress) {
                    viewModelScope.launch { recoverRunsAfterReconnect(installedGatewayConfigId) }
                }
            }
        ) { banner -> _uiState.update { it.copy(connectionBanner = banner) } }
    }

    private suspend fun describeGatewayError(prefix: String, error: Throwable): String {
        val failure = GatewayHttpFailure.from(error)
        return if (failure is GatewayHttpFailure.RateLimited) {
            connectionMessages.backgroundRateLimited(failure.retryAfterMillis)
        } else {
            "$prefix: ${error.message}"
        }
    }

    private val vaultCoordinator by lazy {
        ChatVaultCoordinator(
            gateway = StreamProcessorVaultGateway(streamProcessor),
            scope = viewModelScope,
            uiState = _uiState
        )
    }

    private val vaultInteractor by lazy {
        ChatVaultInteractor(
            onUnlockVault = { if (requireStableGateway()) vaultCoordinator.unlock() },
            onLockVault = vaultCoordinator::lock,
            onGeneratePairingToken = { intent ->
                if (requireStableGateway()) vaultCoordinator.generate(intent)
            },
            onRevokePairingToken = {
                if (requireStableGateway()) vaultCoordinator.revoke(it.tokenId)
            },
            onUpdatePairingToken = { intent ->
                if (requireStableGateway()) vaultCoordinator.update(intent)
            },
            onRegeneratePairingToken = {
                if (requireStableGateway()) vaultCoordinator.regenerate(it.tokenId)
            },
            onClearGeneratedPairingToken = vaultCoordinator::clearGeneratedToken
        )
    }

    init {
        gatewayAuthProvider.setCredentials(resolvedDefaultGatewayBaseUrl, defaultGatewayApiKey)
        _uiState.update {
            it.copy(
                defaultGatewayBaseUrl = resolvedDefaultGatewayBaseUrl,
                gatewayBaseUrl = resolvedDefaultGatewayBaseUrl,
                defaultGatewayApiKey = defaultGatewayApiKey,
                gatewayApiKey = defaultGatewayApiKey
            )
        }
        composerDraftStore?.let { store ->
            _uiState.update { it.copy(composerDraftsLoaded = false) }
            viewModelScope.launch {
                store.drafts
                    .catch { error ->
                        // An unreadable store must not block drafts forever; start from memory.
                        android.util.Log.w("ChatViewModel", "Composer drafts could not be read", error)
                        _uiState.update { it.copy(composerDraftsLoaded = true) }
                    }
                    .collectLatest { persisted ->
                        _uiState.update { state ->
                            state.copy(
                                composerDrafts = persisted + state.composerDrafts,
                                composerDraftsLoaded = true
                            )
                        }
                    }
            }
        }
        gatewayPreferences?.let { preferences ->
            viewModelScope.launch {
                runCatching { preferences.migrateGatewayApiKeyToEncryptedStore() }
                    .onFailure { error ->
                        _uiState.update { state ->
                            state.copy(error = "Secure key migration failed: ${error.message}")
                        }
                    }
                preferences.connectionConfig.collectLatest { config ->
                        val effectiveUrl = config.baseUrlOverride ?: resolvedDefaultGatewayBaseUrl
                        val effectiveKey = when {
                            config.apiKeyOverride != null -> config.apiKeyOverride
                            config.baseUrlOverride == null -> defaultGatewayApiKey
                            else -> ""
                        }
                        runCatching {
                            installGatewayCredentials(
                                baseUrl = effectiveUrl,
                                apiKey = effectiveKey,
                                gatewayId = config.gatewayId,
                                deviceId = config.deviceId
                            )
                        }
                            .onFailure { error ->
                                _uiState.update {
                                    it.copy(error = "Stored gateway configuration is invalid: ${error.message}")
                                }
                            }
                    }
            }
            viewModelScope.launch {
                preferences.onboardingCompleted.collect { completed ->
                    _uiState.update { state ->
                        state.copy(onboardingCompleted = completed)
                    }
                }
            }
            viewModelScope.launch {
                val completed = preferences.onboardingCompleted.first()
                if (!completed) {
                    _uiState.update { it.copy(showOnboarding = true) }
                }
            }
        } ?: refreshGatewayConnectionStatus()

        viewModelScope.launch {
            gatewayConfigIdFlow.filterNotNull().distinctUntilChanged().collect { gatewayConfigId ->
                sendCooldown.bind(gatewayConfigId)
            }
        }
        connectionStatus.start()

        agentPreferencesStore?.let { store ->
            viewModelScope.launch {
                gatewayConfigIdFlow.filterNotNull().collectLatest { gatewayConfigId ->
                    store.observe(gatewayConfigId).collect { prefs ->
                        if (gatewayConfigId != installedGatewayConfigId) return@collect
                        agentPreferencesLoadedFor = gatewayConfigId
                        _uiState.update {
                            it.copy(agentAliases = prefs.aliases, defaultAgentId = prefs.defaultAgentId)
                        }
                        maybeApplyDefaultAgent()
                    }
                }
            }
            viewModelScope.launch {
                _uiState.map { state -> state.availableAgents.map { it.agentId } }
                    .distinctUntilChanged()
                    .collect { maybeApplyDefaultAgent() }
            }
        }

        chatDao.let { dao ->
            viewModelScope.launch {
                launch {
                    gatewayConfigIdFlow.filterNotNull().collectLatest { gatewayConfigId ->
                        dao.getDevMockAgentIds(gatewayConfigId).forEach { agentId ->
                            cancelPendingRetryWork(
                                dao.getPendingMessageIdsForAgent(gatewayConfigId, agentId)
                            )
                        }
                        dao.deleteDevMockAgents(gatewayConfigId)
                        dao.getAgents(gatewayConfigId).collect { agents ->
                            if (gatewayConfigId != installedGatewayConfigId) return@collect
                            val legacySeedAgents = agents.filter { it.isLegacyDevSeed() }
                            legacySeedAgents.forEach {
                                cancelPendingRetryWork(
                                    dao.getPendingMessageIdsForAgent(gatewayConfigId, it.agentId)
                                )
                                dao.deleteAgentData(gatewayConfigId, it.agentId)
                            }
                            val persistedAgents = (agents - legacySeedAgents.toSet()).let { current ->
                                runtimeAgentIds?.let { runtimeIds ->
                                    current.filter { it.agentId in runtimeIds }
                                } ?: current
                            }
                            val resolvedAgents = persistedAgents
                            _uiState.update {
                                it.copy(
                                    availableAgents = resolvedAgents,
                                    activeAgentRuntimeCapabilities = resolvedAgents.runtimeCapabilitiesFor(it.activeAgentId)
                                )
                            }
                            val activeAgentId = _uiState.value.activeAgentId
                            if (resolvedAgents.any { it.agentId == activeAgentId }) {
                                if (sessionCollectionJob?.isActive != true) {
                                    observeSessions(activeAgentId)
                                    observeMessagesAndThoughts(
                                        activeAgentId,
                                        _uiState.value.activeSessionId
                                    )
                                }
                                refreshAgentCommands(activeAgentId)
                                if (activeAgentId == HERMES_AGENT_ID) syncHermesSessions()
                            } else {
                                _uiState.update { it.copy(activeAgentCommands = emptyList()) }
                            }
                        }
                    }
                }
                inboxCollectionJob = launch {
                    gatewayConfigIdFlow.filterNotNull().collectLatest { gatewayConfigId ->
                        dao.getInboxSummaries(gatewayConfigId).collect { summaries ->
                            if (gatewayConfigId != installedGatewayConfigId) return@collect
                            _uiState.update {
                                it.copy(
                                    inboxSummaries = summaries,
                                    initialContentLoaded = true
                                )
                            }
                        }
                    }
                }
                if (gatewayConfigurationReady) {
                    observeSessions(_uiState.value.activeAgentId)
                    observeMessagesAndThoughts(_uiState.value.activeAgentId, _uiState.value.activeSessionId)
                }
            }
        }
    }

    private fun observeSessions(agentId: String) {
        if (chatDao === NoOpChatDao) return
        val dao = chatDao
        val gatewayConfigId = installedGatewayConfigId

        sessionCollectionJob?.cancel()
        sessionCollectionJob = viewModelScope.launch {
            val usesNativeSessions = agentId == HERMES_AGENT_ID && shouldUseNativeHermesSessions(agentId)
            // Until the remote list has settled, a missing active session may simply not be stored yet.
            val remoteSettled = MutableStateFlow(!usesNativeSessions)
            if (usesNativeSessions) {
                // Stored sessions show at once; the remote list arrives as one Room update.
                launch {
                    val remote = runCatching { streamProcessor.listHermesSessions() }
                        .onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(emptyList())
                    if (gatewayConfigId == installedGatewayConfigId) upsertHermesSessions(gatewayConfigId, remote)
                    remoteSettled.value = true
                }
            }
            if (!usesNativeSessions && !ensureSessionExists(gatewayConfigId, agentId)) return@launch
            combine(
                dao.getSessionsForAgent(gatewayConfigId, agentId),
                remoteSettled
            ) { sessions, settled -> sessions to settled }.collect { (sessions, settled) ->
                if (gatewayConfigId != installedGatewayConfigId) return@collect
                val currentState = _uiState.value
                val nextSessionId = sessions.firstOrNull { it.sessionId == currentState.activeSessionId }?.sessionId
                    ?: sessions.firstOrNull()?.sessionId?.takeIf { settled }
                    ?: currentState.activeSessionId
                val shouldResubscribe = nextSessionId != currentState.activeSessionId
                if (shouldResubscribe) beginConversationTransition()
                _uiState.update { state ->
                    state.copy(availableSessions = sessions, activeSessionId = nextSessionId)
                }
                if (shouldResubscribe) {
                    observeMessagesAndThoughts(agentId, nextSessionId)
                }
            }
        }
    }

    private fun observeMessagesAndThoughts(agentId: String, sessionId: String) {
        if (chatDao === NoOpChatDao) return
        val dao = chatDao
        val gatewayConfigId = installedGatewayConfigId
        
        messageCollectionJob?.cancel()
        messageCollectionJob = viewModelScope.launch {
            dao.getMessages(gatewayConfigId, agentId, sessionId)
                .map { entities -> entities.map { it.toChatMessage() } }
                .flowOn(presentationContext)
                .collect { mappedMessages ->
                if (gatewayConfigId != installedGatewayConfigId) return@collect
                _uiState.update { state ->
                    if (state.activeAgentId != agentId || state.activeSessionId != sessionId) state
                    else state.copy(messages = mappedMessages)
                }
            }
        }

        runActivityCollectionJob?.cancel()
        runActivityCollectionJob = viewModelScope.launch {
            dao.observeLatestAgentRun(gatewayConfigId, agentId, sessionId)
                .map { entity ->
                    PersistedRunPresentation(
                        activity = entity?.toRunActivityUiState(),
                        pendingApproval = entity?.toPendingApproval()
                    )
                }
                .distinctUntilChanged { previous, next ->
                    previous.activity.forActivityPresentationComparison() ==
                        next.activity.forActivityPresentationComparison() &&
                        previous.pendingApproval == next.pendingApproval
                }
                .flowOn(presentationContext)
                .collect { presentation ->
                if (gatewayConfigId != installedGatewayConfigId) return@collect
                _uiState.update { state ->
                    if (state.activeAgentId != agentId || state.activeSessionId != sessionId) state
                    else {
                        val nextState = state.copy(
                        runActivity = presentation.activity,
                        pendingActionApproval = presentation.pendingApproval
                            ?: state.pendingActionApproval?.takeUnless { it.action == "approval.respond" }
                        )
                        if (presentation.activity?.phase in setOf(
                                RunPhaseUi.COMPLETED,
                                RunPhaseUi.FAILED,
                                RunPhaseUi.STOPPED
                            )
                        ) {
                            nextState.copy(
                                streamingText = "",
                                streamingState = StreamingState.Idle,
                                activeRunId = null,
                                pendingActionApproval = null,
                                isLoading = false
                            )
                        } else {
                            nextState
                        }
                    }
                }
            }
        }
    }

    /**
     * True while the given conversation is on screen with a live answer. Re-entering it (rotation, theme
     * change, Back and tap again, its notification) must not count as leaving, which stops the run.
     */
    private fun isRunningConversation(agentId: String, sessionId: String): Boolean {
        val state = _uiState.value
        return state.activeAgentId == agentId && state.activeSessionId == sessionId &&
            (state.streamingState.isActive() || streamingJob?.isActive == true)
    }

    private fun switchAgent(agentId: String, sessionId: String? = null) {
        openChatRequest++
        val nextSessionId = sessionId ?: _uiState.value.availableSessions.firstOrNull { it.agentId == agentId }?.sessionId
            ?: defaultSessionId(agentId)
        if (isRunningConversation(agentId, nextSessionId)) {
            _uiState.update { it.copy(showSessionPicker = false) }
            return
        }
        beginConversationTransition()
        _uiState.update {
            it.copy(
                activeAgentId = agentId,
                activeSessionId = nextSessionId,
                messages = emptyList(),
                runActivity = null,
                activeGenerativeUi = null,
                streamingText = "",
                streamingState = StreamingState.Idle,
                activeRunId = null,
                pendingActionApproval = null,
                commandCompletions = emptyList(),
                commandCompletionReplaceFrom = 0,
                showSessionPicker = false,
                isLoading = false,
                error = null,
                activeAgentRuntimeCapabilities = it.availableAgents.runtimeCapabilitiesFor(agentId),
                editingMessage = it.editingMessage.takeIf {
                    _ -> it.activeAgentId == agentId && it.activeSessionId == nextSessionId
                }
            )
        }
        observeSessions(agentId)
        observeMessagesAndThoughts(agentId, nextSessionId)
        refreshAgentCommands(agentId)
    }

    private fun openChat(agentId: String, sessionId: String?) {
        val targetSessionId = sessionId ?: run {
            switchAgent(agentId, null)
            return
        }
        if (
            chatDao === NoOpChatDao ||
            agentId != HERMES_AGENT_ID ||
            isRunningConversation(agentId, targetSessionId)
        ) {
            switchAgent(agentId, targetSessionId)
            return
        }
        val request = ++openChatRequest
        val revision = gatewayConfigRevision
        val gatewayConfigId = installedGatewayConfigId
        launchConnectionScoped {
            val local = chatDao.getSession(gatewayConfigId, agentId, targetSessionId)
            if (local?.isRemote == true) {
                runCatching {
                    val activated = streamProcessor.activateHermesSession(targetSessionId)
                    upsertHermesSession(gatewayConfigId, activated)
                    syncHermesSessionHistory(gatewayConfigId, activated)
                }.onFailure { error ->
                    if (revision == gatewayConfigRevision) {
                        val message = describeGatewayError(
                            "This Hermes session opened from local history, but remote refresh failed",
                            error
                        )
                        _uiState.update { it.copy(error = message) }
                    }
                }
            }
            // The latest tap wins: a slow refresh must not pull the user back to an older choice.
            if (
                request == openChatRequest &&
                revision == gatewayConfigRevision &&
                !gatewayTransitionInProgress
            ) {
                switchAgent(agentId, targetSessionId)
            }
        }
    }

    private fun beginConversationTransition(): kotlinx.coroutines.Job? {
        val cancellationJob = cancelStreaming()
        activeConversationRevision++
        return cancellationJob
    }

    private fun refreshAgentCommands(
        agentId: String,
        revision: Long = gatewayConfigRevision
    ) {
        launchConnectionScoped {
            val commands = runCatching { streamProcessor.listAgentCommands(agentId) }
                .getOrDefault(emptyList())
                .toInputCommandChips()
            if (revision == gatewayConfigRevision && _uiState.value.activeAgentId == agentId) {
                _uiState.update { it.copy(activeAgentCommands = commands) }
            }
        }
    }

    private fun syncHermesSessions(revision: Long = gatewayConfigRevision) {
        if (chatDao === NoOpChatDao) return
        // Entry, foreground and discovery all ask for a sync; one already running answers them.
        if (hermesSyncJob?.isActive == true && hermesSyncRevision == revision) return
        val gatewayConfigId = installedGatewayConfigId
        hermesSyncRevision = revision
        hermesSyncJob = launchConnectionScoped {
            runCatching { syncHermesSessionsNow(revision, gatewayConfigId) }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    /** Lists Hermes stored sessions and upserts them; throws on failure (T5-F2 refresh reports it). */
    private suspend fun syncHermesSessionsNow(revision: Long, gatewayConfigId: String) {
        if (chatDao === NoOpChatDao) return
        val sessions = streamProcessor.listHermesSessions()
        if (revision != gatewayConfigRevision) return
        upsertHermesSessions(gatewayConfigId, sessions)
        val active = _uiState.value
        val activeRemote = sessions.firstOrNull {
            it.agentId == active.activeAgentId && it.sessionId == active.activeSessionId
        }
        if (activeRemote != null) {
            runCatching { syncHermesSessionHistory(gatewayConfigId, activeRemote) }
                .onFailure { if (it is CancellationException) throw it }
        }
    }

    /**
     * Re-fetches `GET /api/agents` (health, capabilities, `validatedAt`), persists the agents and
     * publishes them. Throws on failure. Every write is guarded by [revision].
     */
    private suspend fun refreshAgentsNow(revision: Long, gatewayConfigId: String): List<AgentEntity> {
        val agents = streamProcessor.listConnectedAgents()
        if (revision != gatewayConfigRevision) return emptyList()
        val entities = agents.map { it.toAgentEntity(gatewayConfigId) }
        runtimeAgentIds = entities.mapTo(mutableSetOf()) { it.agentId }
        entities.forEach {
            if (revision != gatewayConfigRevision) return emptyList()
            chatDao.insertAgent(it)
        }
        if (revision != gatewayConfigRevision) return emptyList()
        _uiState.update { state ->
            if (revision != gatewayConfigRevision) return@update state
            val nextAgents = entities.sortedBy { it.agentId }
            state.copy(
                availableAgents = nextAgents,
                activeAgentRuntimeCapabilities = nextAgents.runtimeCapabilitiesFor(state.activeAgentId)
            )
        }
        return entities
    }

    /** T5-F2: user-facing copy for a failed refresh. Never includes the URL or the response body. */
    private suspend fun refreshFailureMessage(error: Throwable): String {
        when (val failure = GatewayHttpFailure.from(error)) {
            is GatewayHttpFailure.RateLimited ->
                return connectionMessages.backgroundRateLimited(failure.retryAfterMillis)
            is GatewayHttpFailure.Unavailable -> failure.retryAfterMillis?.let {
                return connectionMessages.sendUnavailable(it)
            }
            else -> Unit
        }
        val status = GatewayHttpFailure.responseOf(error)?.status?.value
        return when {
            status == 401 || status == 403 -> connectionMessages.refreshNeedsReconnect()
            status != null && status in 400..499 -> connectionMessages.refreshRejected(status)
            status != null && status >= 500 -> connectionMessages.refreshServerUnavailable(status)
            status != null -> connectionMessages.refreshRejected(status)
            isNoConnectionFailure(error) -> connectionMessages.refreshNoConnection()
            // Reached the Gateway but could not read the body (kotlinx SerializationException,
            // Ktor JsonConvertException, a captive-portal HTML page...).
            else -> connectionMessages.refreshInvalidResponse()
        }
    }

    /** No HTTP response at all: socket, DNS, TLS and Ktor timeout failures are all IOExceptions. */
    private fun isNoConnectionFailure(error: Throwable): Boolean =
        generateSequence(error) { it.cause.takeIf { cause -> cause !== it } }.take(8).any {
            it is java.io.IOException || it is java.nio.channels.UnresolvedAddressException
        }

    /**
     * Runs a single-flight refresh that reports through a [RefreshUiState] slot of [ChatUiState].
     * [currentJob]/[setJob] hold the in-flight job; a second call while it runs is ignored.
     */
    private fun runRefresh(
        currentJob: kotlinx.coroutines.Job?,
        setJob: (kotlinx.coroutines.Job) -> Unit,
        read: (ChatUiState) -> RefreshUiState,
        write: (ChatUiState, RefreshUiState) -> ChatUiState,
        work: suspend (revision: Long, gatewayConfigId: String) -> Unit
    ) {
        if (currentJob?.isActive == true || read(_uiState.value).refreshing) return
        val revision = gatewayConfigRevision
        val gatewayConfigId = installedGatewayConfigId
        val job = launchConnectionScoped {
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            _uiState.update { write(it, read(it).copy(refreshing = true, error = null)) }
            try {
                work(revision, gatewayConfigId)
                _uiState.update {
                    if (revision != gatewayConfigRevision) return@update it
                    write(it, read(it).copy(refreshing = false, lastSucceededAt = System.currentTimeMillis()))
                }
            } catch (error: CancellationException) {
                _uiState.update { write(it, read(it).copy(refreshing = false)) }
                throw error
            } catch (error: Exception) {
                val message = refreshFailureMessage(error)
                _uiState.update {
                    if (revision != gatewayConfigRevision) return@update it
                    val current = read(it)
                    write(
                        it,
                        current.copy(refreshing = false, error = message, errorSerial = current.errorSerial + 1)
                    )
                }
            }
        }
        setJob(job)
    }

    /** T5-F2 Home: agents first, then Hermes stored sessions (the same work as startup). */
    private fun refreshInbox() {
        runRefresh(
            currentJob = inboxRefreshJob,
            setJob = { inboxRefreshJob = it },
            read = { it.inboxRefresh },
            write = { state, refresh -> state.copy(inboxRefresh = refresh) }
        ) { revision, gatewayConfigId ->
            val agents = refreshAgentsNow(revision, gatewayConfigId)
            if (agents.any { it.agentId == HERMES_AGENT_ID }) {
                syncHermesSessionsNow(revision, gatewayConfigId)
            }
        }
    }

    /** T5-F2 Agents: agents list plus the active agent's command catalog. */
    private fun refreshAgents() {
        runRefresh(
            currentJob = agentsRefreshJob,
            setJob = { agentsRefreshJob = it },
            read = { it.agentsRefresh },
            write = { state, refresh -> state.copy(agentsRefresh = refresh) }
        ) { revision, gatewayConfigId ->
            refreshAgentsNow(revision, gatewayConfigId)
            if (revision == gatewayConfigRevision) {
                refreshAgentCommands(_uiState.value.activeAgentId, revision)
            }
        }
    }

    /** Per-agent health refresh (T5-F3 details sheet). Reports through [ChatUiState.agentsRefresh]. */
    private fun refreshAgentHealth(agentId: String) {
        runRefresh(
            currentJob = agentsRefreshJob,
            setJob = { agentsRefreshJob = it },
            read = { it.agentsRefresh },
            write = { state, refresh -> state.copy(agentsRefresh = refresh) }
        ) { revision, gatewayConfigId ->
            refreshAgentsNow(revision, gatewayConfigId)
            if (revision == gatewayConfigRevision) {
                refreshAgentCommands(agentId, revision)
                if (agentId == HERMES_AGENT_ID) syncHermesSessions(revision)
            }
        }
    }

    /**
     * T5-F3: the first time the agents list resolves for a gateway config, open the default agent
     * unless the user already chose a conversation or the active conversation has messages.
     */
    private fun maybeApplyDefaultAgent() {
        val gatewayConfigId = installedGatewayConfigId
        if (defaultAgentAppliedFor == gatewayConfigId) return
        if (agentPreferencesLoadedFor != gatewayConfigId) return
        if (!gatewayConfigurationReady || gatewayTransitionInProgress) return
        val state = _uiState.value
        if (state.availableAgents.isEmpty()) return
        defaultAgentAppliedFor = gatewayConfigId
        val defaultAgentId = state.defaultAgentId ?: return
        if (conversationChosenByUser || state.messages.isNotEmpty()) return
        if (state.activeAgentId == defaultAgentId) return
        if (state.availableAgents.none { it.agentId == defaultAgentId }) return
        switchAgent(defaultAgentId)
    }

    private fun setAgentAlias(agentId: String, alias: String?) {
        val store = agentPreferencesStore ?: return
        val gatewayConfigId = installedGatewayConfigId
        val gatewayName = _uiState.value.availableAgents.firstOrNull { it.agentId == agentId }?.name
        val sanitized = alias?.let(com.universal.messenger.prefs.AgentPreferencesStore::sanitizeAlias)
            ?.takeUnless { it == gatewayName }
        viewModelScope.launch { store.setAlias(gatewayConfigId, agentId, sanitized) }
    }

    private fun setDefaultAgent(agentId: String?) {
        val store = agentPreferencesStore ?: return
        val gatewayConfigId = installedGatewayConfigId
        viewModelScope.launch { store.setDefaultAgent(gatewayConfigId, agentId) }
    }

    /** T5-F3: command catalog for the details sheet; separate from `activeAgentCommands`. */
    private fun loadAgentDetails(agentId: String) {
        val revision = gatewayConfigRevision
        agentDetailsJob?.cancel()
        _uiState.update { it.copy(agentDetails = AgentDetailsUiState(agentId)) }
        agentDetailsJob = launchConnectionScoped {
            val next = try {
                val commands = streamProcessor.listAgentCommands(agentId).map {
                    AgentCommandUi(
                        name = it.name,
                        description = it.description,
                        category = it.category,
                        risk = it.risk,
                        aliases = it.aliases
                    )
                }
                AgentDetailsUiState(agentId, commands, LoadState.Loaded)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val state = when (GatewayHttpFailure.responseOf(error)?.status?.value) {
                    501 -> LoadState.Unsupported
                    404 -> LoadState.NotFound
                    else -> LoadState.Unavailable(refreshFailureMessage(error))
                }
                AgentDetailsUiState(agentId, commandsState = state)
            }
            _uiState.update {
                if (revision != gatewayConfigRevision || it.agentDetails?.agentId != agentId) return@update it
                it.copy(agentDetails = next)
            }
        }
    }

    private fun removeAgent(agentId: String) {
        val dao = chatDao
        val revision = gatewayConfigRevision
        val gatewayConfigId = installedGatewayConfigId
        val agentName = _uiState.value.availableAgents.firstOrNull { it.agentId == agentId }?.let {
            agentDisplayNameFor(it.agentId, it.name)
        }.orEmpty()
        if (_uiState.value.agentRemoval?.inProgress == true) return
        launchConnectionScoped {
            _uiState.update {
                if (revision != gatewayConfigRevision) return@update it
                it.copy(
                    agentRemoval = AgentRemovalUiState(
                        agentId = agentId,
                        agentName = agentName,
                        inProgress = true,
                        completedSerial = agentRemovalSerial
                    )
                )
            }
            try {
                cancelPendingRetryWork(
                    dao.getPendingMessageIdsForAgent(gatewayConfigId, agentId)
                )
                val cancellationJob = if (_uiState.value.activeAgentId == agentId) {
                    beginConversationTransition()
                } else {
                    null
                }
                cancellationJob?.join()
                cancelPendingRetryWork(
                    dao.getPendingMessageIdsForAgent(gatewayConfigId, agentId)
                )
                if (revision != gatewayConfigRevision) return@launchConnectionScoped
                streamProcessor.deleteAgent(agentId)
                if (revision != gatewayConfigRevision) return@launchConnectionScoped
                dao.deleteAgentData(gatewayConfigId, agentId)
                if (revision != gatewayConfigRevision) return@launchConnectionScoped
                agentPreferencesStore?.removeAgent(gatewayConfigId, agentId)
                if (revision != gatewayConfigRevision) return@launchConnectionScoped
                val completedSerial = ++agentRemovalSerial
                _uiState.update { state ->
                    if (revision != gatewayConfigRevision) return@update state
                    val remaining = state.availableAgents.filterNot { it.agentId == agentId }
                    // T5-F3: fall back to the default agent first.
                    val nextAgent = remaining.firstOrNull { it.agentId == state.defaultAgentId }
                        ?: remaining.firstOrNull()
                    val removedWasActive = state.activeAgentId == agentId
                    state.copy(
                        availableAgents = remaining,
                        activeAgentId = if (removedWasActive) nextAgent?.agentId.orEmpty() else state.activeAgentId,
                        activeSessionId = if (removedWasActive) {
                            nextAgent?.let { defaultSessionId(it.agentId) }.orEmpty()
                        } else {
                            state.activeSessionId
                        },
                        activeAgentCommands = if (removedWasActive) emptyList() else state.activeAgentCommands,
                        composerDrafts = state.composerDrafts.filterKeys { key -> !key.startsWith("$agentId:") },
                        agentAliases = state.agentAliases - agentId,
                        defaultAgentId = state.defaultAgentId.takeUnless { it == agentId },
                        agentDetails = state.agentDetails?.takeUnless { it.agentId == agentId },
                        agentRemoval = AgentRemovalUiState(
                            agentId = agentId,
                            agentName = agentName,
                            inProgress = false,
                            completedSerial = completedSerial
                        )
                    )
                }
                if (revision != gatewayConfigRevision) return@launchConnectionScoped
                val nextAgentId = _uiState.value.activeAgentId
                if (nextAgentId.isNotBlank()) {
                    observeSessions(nextAgentId)
                    observeMessagesAndThoughts(nextAgentId, _uiState.value.activeSessionId)
                    refreshAgentCommands(nextAgentId)
                    if (nextAgentId == HERMES_AGENT_ID) syncHermesSessions(revision)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                val message = refreshFailureMessage(error)
                _uiState.update {
                    if (revision != gatewayConfigRevision) return@update it
                    it.copy(
                        agentRemoval = AgentRemovalUiState(
                            agentId = agentId,
                            agentName = agentName,
                            inProgress = false,
                            error = message,
                            completedSerial = agentRemovalSerial
                        )
                    )
                }
            }
        }
    }

    private fun agentDisplayNameFor(agentId: String, gatewayName: String): String =
        _uiState.value.agentAliases[agentId]?.takeIf { it.isNotBlank() } ?: gatewayName

    private fun registerAgent(name: String, endpoint: String, description: String) {
        val dao = chatDao
        val revision = gatewayConfigRevision
        val gatewayConfigId = installedGatewayConfigId
        launchConnectionScoped {
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            val agentId = name.lowercase().replace(" ", "_")
            val newAgent = AgentEntity(
                gatewayConfigId = gatewayConfigId,
                agentId = agentId,
                name = name,
                avatarUrl = "",
                description = description,
                endpoint = endpoint
            )
            dao.insertAgent(newAgent)
        }
    }

    private suspend fun installGatewayCredentials(
        baseUrl: String,
        apiKey: String,
        gatewayId: String? = null,
        deviceId: String? = null,
        activationAllowed: () -> Boolean = { true },
        persistCredentials: suspend () -> Unit = {}
    ) {
        gatewayInstallMutex.lock()
        try {
            installGatewayCredentialsLocked(
                baseUrl = baseUrl,
                apiKey = apiKey,
                gatewayId = gatewayId,
                deviceId = deviceId,
                activationAllowed = activationAllowed,
                persistCredentials = persistCredentials
            )
        } finally {
            gatewayInstallMutex.unlock()
        }
    }

    /**
     * Activates a verified, origin-bound device token. The preferences write and Room identity
     * migration complete before the legacy operator credential is no longer reachable by the app.
     */
    suspend fun activateDeviceCredential(bundle: GatewayCredentialBundle) {
        installGatewayCredentials(
            baseUrl = bundle.gatewayUrl,
            apiKey = bundle.deviceToken,
            gatewayId = bundle.gatewayId,
            deviceId = bundle.deviceId,
            persistCredentials = {
                gatewayPreferences?.setDeviceCredentialsOverride(
                    url = bundle.gatewayUrl,
                    gatewayId = bundle.gatewayId,
                    deviceId = bundle.deviceId,
                    deviceToken = bundle.deviceToken
                )
            }
        )
    }

    private suspend fun installGatewayCredentialsLocked(
        baseUrl: String,
        apiKey: String,
        gatewayId: String?,
        deviceId: String?,
        activationAllowed: () -> Boolean,
        persistCredentials: suspend () -> Unit
    ) {
        val normalizedUrl = GatewayUrlPolicy.normalizeBaseUrl(baseUrl)
            ?: throw IllegalArgumentException(
                "Gateway must use HTTPS (or an approved local development host)."
            )
        val normalizedKey = apiKey.trim()
        if (
            normalizedKey.isBlank() &&
            !GatewayUrlPolicy.isApprovedLocalDevelopmentBaseUrl(normalizedUrl)
        ) {
            throw IllegalArgumentException("A gateway access key is required for HTTPS connections.")
        }
        val normalizedGatewayId = gatewayId?.trim()?.takeIf { it.isNotEmpty() }
        val nextGatewayConfigId = normalizedGatewayId?.let(GatewayConnectionIdentity::id)
            ?: GatewayConnectionIdentity.legacyId(normalizedUrl, normalizedKey)
        val isInitialHydration = !gatewayConfigurationReady
        val previousGatewayBaseUrl = installedGatewayBaseUrl
        val previousGatewayConfigId = installedGatewayConfigId
        val credentialsMatch =
            installedGatewayBaseUrl == normalizedUrl &&
            installedGatewayApiKey == normalizedKey &&
            installedGatewayDeviceId == deviceId &&
            installedGatewayConfigId == nextGatewayConfigId
        if (!activationAllowed()) throw CancellationException("Superseded gateway activation")
        if (!isInitialHydration && credentialsMatch) {
            persistCredentials()
            if (_uiState.value.gatewayConnectionStatus == GatewayConnectionStatus.Unknown) {
                refreshGatewayConnectionStatus()
            }
            return
        }

        val configurationChanged = !isInitialHydration && (
            installedGatewayBaseUrl != normalizedUrl ||
                installedGatewayConfigId != nextGatewayConfigId
            )
        val shouldRekeyGatewayData = configurationChanged &&
            installedGatewayBaseUrl == normalizedUrl &&
            normalizedGatewayId != null
        val hasLegacyData = chatDao.countLegacyGatewayRows() > 0
        if (hasLegacyData) {
            check(chatDao.countGatewayRows(nextGatewayConfigId) == 0) {
                "Legacy and scoped gateway data cannot be merged automatically."
            }
        }
        val previousPersistedConfig = gatewayPreferences?.connectionConfig?.first()
        if (!activationAllowed()) throw CancellationException("Superseded gateway activation")
        var gatewayCommitCompleted = false
        var rekeyedGatewayData = false
        gatewayTransitionInProgress = true
        gatewayConfigRevision++
        try {
            cancelOtherSetupRedemption()
            cancelConnectionScopedJobs()
            sessionCollectionJob?.cancel()
            messageCollectionJob?.cancel()
            runActivityCollectionJob?.cancel()
            sessionCollectionJob?.join()
            messageCollectionJob?.join()
            runActivityCollectionJob?.join()
            if (configurationChanged || hasLegacyData) {
                val finishingJob = streamingJob?.takeIf { completingRunId != null && it.isActive }
                val cancellation = if (configurationChanged) {
                    cancelStreaming(requestUpstreamStop = false)
                } else {
                    null
                }
                (cancellation ?: finishingJob)?.join()
                if (configurationChanged) {
                    activeConversationRevision++
                    vaultCoordinator.lock()
                }
                try {
                    onGatewayChanged?.invoke()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.w("ChatViewModel", "Unable to await retry cancellation", error)
                }
                if (configurationChanged) {
                    visibleConversation = null
                    surfaceEvents?.onGatewayChanged(previousGatewayConfigId)
                }
            }
            if (!activationAllowed()) throw CancellationException("Superseded gateway activation")
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                persistCredentials()
                if (!activationAllowed()) {
                    if (previousPersistedConfig != null) {
                        gatewayPreferences.restoreConnectionConfig(previousPersistedConfig)
                    }
                    throw CancellationException("Superseded gateway activation")
                }
                if (shouldRekeyGatewayData) {
                    rekeyedGatewayData = chatDao.rekeyGatewayData(
                        oldId = previousGatewayConfigId,
                        newId = nextGatewayConfigId
                    )
                }
                gatewayAuthProvider.setCredentials(normalizedUrl, normalizedKey)
                streamProcessor.updateGatewayBaseUrl(normalizedUrl)
                installedGatewayBaseUrl = normalizedUrl
                installedGatewayApiKey = normalizedKey
                installedGatewayDeviceId = deviceId
                installedGatewayConfigId = nextGatewayConfigId
                gatewayConfigurationReady = true
                runtimeAgentIds = emptySet()
                val ownsActivation = activationAllowed()
                gatewayConfigIdFlow.value = nextGatewayConfigId
                _uiState.update { state ->
                    state.copy(
                        gatewayBaseUrl = normalizedUrl,
                        gatewayApiKey = if (normalizedGatewayId == null) normalizedKey else "",
                        gatewayUsesDeviceCredential = normalizedGatewayId != null,
                        currentGatewayDeviceId = deviceId,
                        gatewayConnectionStatus = GatewayConnectionStatus.Unknown,
                        setupDiscover = null,
                        setupDiscoverError = null,
                        setupHermesReady = false,
                        availableAgents = emptyList(),
                        availableSessions = emptyList(),
                        inboxSummaries = emptyList(),
                        messages = emptyList(),
                        runActivity = null,
                        activeAgentCommands = emptyList(),
                        activeAgentRuntimeCapabilities = AgentRuntimeCapabilities(),
                        streamingText = "",
                        streamingState = StreamingState.Idle,
                        activeRunId = null,
                        pendingActionApproval = null,
                        vaultUnlocked = false,
                        vaultPairingTokens = emptyList(),
                        lastGeneratedPairingToken = null,
                        auditEvents = emptyList(),
                        auditLogError = null,
                        auditLogLoading = false,
                        composerDrafts = if (configurationChanged) emptyMap() else state.composerDrafts,
                        // T3-F2: an edit session holds a Room id of the previous gateway, and any in-flight
                        // rewind was cancelled above, so it never survives a gateway switch or stays "submitting".
                        editingMessage = if (configurationChanged) {
                            null
                        } else {
                            state.editingMessage?.copy(isSubmitting = false)
                        },
                        initialContentLoaded = false,
                        inboxRefresh = RefreshUiState(),
                        agentsRefresh = RefreshUiState(),
                        agentAliases = if (configurationChanged) emptyMap() else state.agentAliases,
                        defaultAgentId = if (configurationChanged) null else state.defaultAgentId,
                        agentDetails = null,
                        agentRemoval = null,
                        systemStatus = SystemStatusUiState(gatewayRevision = gatewayConfigRevision),
                        isLoading = if (ownsActivation) false else state.isLoading,
                        error = if (ownsActivation) null else state.error
                    )
                }
                gatewayCommitCompleted = true
                val adoptedLegacyData = chatDao.adoptLegacyData(nextGatewayConfigId)
                if (adoptedLegacyData) {
                    chatDao.releaseAllSendingClaims(
                        gatewayConfigId = nextGatewayConfigId,
                        timestamp = System.currentTimeMillis()
                    )
                }
                if (adoptedLegacyData || isInitialHydration) {
                    chatDao.getPendingUserMessages(nextGatewayConfigId).forEach { message ->
                        retryScheduler?.invoke(message.id, normalizedUrl, nextGatewayConfigId)
                    }
                    resumePersistedAgentRun(nextGatewayConfigId)
                }
                if (configurationChanged && !rekeyedGatewayData) {
                    chatDao.blockPendingMessagesForGatewayChange(previousGatewayConfigId)
                }
            }
        } catch (error: Throwable) {
            val ownsActivation = activationAllowed()
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                if (!gatewayCommitCompleted) {
                    if (previousPersistedConfig != null) {
                        gatewayPreferences.restoreConnectionConfig(previousPersistedConfig)
                    }
                    gatewayConfigurationReady = !isInitialHydration
                    gatewayConfigIdFlow.value = installedGatewayConfigId.takeUnless { isInitialHydration }
                    if (configurationChanged) {
                        chatDao.releaseAllSendingClaims(
                            gatewayConfigId = previousGatewayConfigId,
                            timestamp = System.currentTimeMillis()
                        )
                        chatDao.getRetryableUserMessages(previousGatewayConfigId).forEach { message ->
                            retryScheduler?.invoke(
                                message.id,
                                previousGatewayBaseUrl,
                                previousGatewayConfigId
                            )
                        }
                    }
                }
                if (ownsActivation && !gatewayCommitCompleted) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            initialContentLoaded = it.initialContentLoaded || isInitialHydration
                        )
                    }
                }
            }
            gatewayTransitionInProgress = false
            if (gatewayConfigurationReady) {
                observeSessions(_uiState.value.activeAgentId)
                observeMessagesAndThoughts(
                    _uiState.value.activeAgentId,
                    _uiState.value.activeSessionId
                )
                refreshGatewayConnectionStatus()
            }
            throw error
        } finally {
            gatewayTransitionInProgress = false
        }
        if (!activationAllowed()) throw CancellationException("Superseded gateway activation")
        observeSessions(_uiState.value.activeAgentId)
        observeMessagesAndThoughts(
            _uiState.value.activeAgentId,
            _uiState.value.activeSessionId
        )
        refreshGatewayConnectionStatus()
    }

    private fun updateGatewayBaseUrl(baseUrl: String) {
        invalidateSetupRedemption()
        val normalized = GatewayUrlPolicy.normalizeBaseUrl(baseUrl)
        if (normalized == null) {
            _uiState.update {
                it.copy(error = "Gateway must use HTTPS (or an approved local development host).")
            }
            return
        }
        viewModelScope.launch {
            try {
                installGatewayCredentials(normalized, "") {
                    gatewayPreferences?.setGatewayBaseUrlOverride(normalized)
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(error = "Unable to save gateway URL: ${error.message}")
                }
            }
        }
    }

    private fun resetGatewayBaseUrl() {
        invalidateSetupRedemption()
        viewModelScope.launch {
            try {
                installGatewayCredentials(resolvedDefaultGatewayBaseUrl, defaultGatewayApiKey) {
                    gatewayPreferences?.clearGatewayBaseUrlOverride()
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(error = "Unable to reset gateway URL: ${error.message}")
                }
            }
        }
    }

    private fun refreshGatewayConnectionStatus() {
        val revision = gatewayConfigRevision
        launchConnectionScoped {
            _uiState.update {
                if (revision != gatewayConfigRevision) return@update it
                it.copy(gatewayConnectionStatus = GatewayConnectionStatus.Checking)
            }
            val result = runCatching { streamProcessor.probeGatewayStatus() }
                .getOrDefault(GatewayProbeResult.OFFLINE)
            _uiState.update {
                if (revision != gatewayConfigRevision) return@update it
                it.copy(
                    gatewayConnectionStatus = when (result) {
                        GatewayProbeResult.ONLINE -> GatewayConnectionStatus.Online
                        GatewayProbeResult.UNAUTHENTICATED -> GatewayConnectionStatus.NeedsReconnect
                        GatewayProbeResult.OFFLINE -> GatewayConnectionStatus.Offline
                    }
                )
            }
            if (result == GatewayProbeResult.ONLINE && revision == gatewayConfigRevision) {
                refreshSetupDiscover(revision)
            }
        }
    }

    /** T5-F5: single flight, revision guarded, and never before a server-requested retry time. */
    private fun refreshSystemStatus() {
        val current = _uiState.value.systemStatus
        if (systemStatusJob?.isActive == true || current.loading) return
        val requestedAt = System.currentTimeMillis()
        if (current.retryNotBefore != null && requestedAt < current.retryNotBefore) return
        val revision = gatewayConfigRevision
        systemStatusJob = launchConnectionScoped {
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            _uiState.update { it.copy(systemStatus = it.systemStatus.copy(loading = true)) }
            try {
                val status = streamProcessor.fetchSystemStatus()
                _uiState.update {
                    if (revision != gatewayConfigRevision) return@update it
                    it.copy(
                        systemStatus = it.systemStatus.copy(
                            status = status,
                            loading = false,
                            failure = null,
                            fetchedAt = System.currentTimeMillis(),
                            retryNotBefore = null
                        )
                    )
                }
            } catch (error: CancellationException) {
                _uiState.update { it.copy(systemStatus = it.systemStatus.copy(loading = false)) }
                throw error
            } catch (error: com.universal.messenger.network.SystemStatusException) {
                val failure = error.failure
                val waitSeconds = when (failure) {
                    is com.universal.messenger.network.SystemStatusFailure.RateLimited -> failure.retryAfterSeconds
                    is com.universal.messenger.network.SystemStatusFailure.Unavailable -> failure.retryAfterSeconds
                    else -> null
                }
                _uiState.update {
                    if (revision != gatewayConfigRevision) return@update it
                    it.copy(
                        systemStatus = it.systemStatus.copy(
                            loading = false,
                            failure = failure,
                            failureSerial = it.systemStatus.failureSerial + 1,
                            retryNotBefore = waitSeconds?.let { seconds ->
                                System.currentTimeMillis() + seconds * 1_000
                            }
                        )
                    )
                }
            }
        }
    }

    private fun refreshDevices() {
        val revision = gatewayConfigRevision
        launchConnectionScoped {
            _uiState.update { it.copy(devicesLoading = true, devicesError = null) }
            try {
                val devices = streamProcessor.fetchDevices()
                _uiState.update {
                    if (revision != gatewayConfigRevision) it else it.copy(
                        devices = devices,
                        devicesLoading = false,
                        devicesError = null
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    if (revision != gatewayConfigRevision) it else it.copy(
                        devicesLoading = false,
                        devicesError = error.message ?: "Unable to load devices."
                    )
                }
            }
        }
    }

    private fun revokeDevice(deviceId: String) {
        val revision = gatewayConfigRevision
        launchConnectionScoped {
            _uiState.update { it.copy(devicesLoading = true, devicesError = null) }
            try {
                streamProcessor.revokeDevice(deviceId)
                if (deviceId == installedGatewayDeviceId) {
                    _uiState.update {
                        if (revision != gatewayConfigRevision) it else it.copy(
                            devices = it.devices.filterNot { device -> device.deviceId == deviceId },
                            devicesLoading = false,
                            gatewayConnectionStatus = GatewayConnectionStatus.NeedsReconnect
                        )
                    }
                    return@launchConnectionScoped
                }
                val devices = streamProcessor.fetchDevices()
                _uiState.update {
                    if (revision != gatewayConfigRevision) it else it.copy(
                        devices = devices,
                        devicesLoading = false
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    if (revision != gatewayConfigRevision) it else it.copy(
                        devicesLoading = false,
                        devicesError = error.message ?: "Unable to revoke device."
                    )
                }
            }
        }
    }

    private fun refreshSetupDiscover(revision: Long = gatewayConfigRevision) {
        val gatewayConfigId = installedGatewayConfigId
        launchConnectionScoped {
            runCatching { streamProcessor.fetchSetupDiscover() }
                .onSuccess { discover ->
                    if (revision != gatewayConfigRevision) return@onSuccess
                    val discoveredAgents = buildList {
                        addAll(discover.agents)
                        discover.hermes.agent?.let(::add)
                    }.distinctBy { it.agentId }
                    runtimeAgentIds = discoveredAgents.mapTo(mutableSetOf()) { it.agentId }
                    _uiState.update {
                        if (revision != gatewayConfigRevision) return@update it
                        // Do not clear `error` here. Discover refresh runs after cancelled /
                        // restored gateway transitions and must not wipe setup failures or
                        // other user-visible errors that raced with the background probe.
                        it.copy(
                            setupDiscover = discover,
                            setupDiscoverError = null,
                            setupHermesReady = discover.hermes.registered || discover.hermes.bridgeReady,
                            availableAgents = discoveredAgents.map { agent -> agent.toAgentEntity(gatewayConfigId) },
                            activeAgentRuntimeCapabilities = discoveredAgents
                                .map { agent -> agent.toAgentEntity(gatewayConfigId) }
                                .runtimeCapabilitiesFor(it.activeAgentId)
                        )
                    }
                    if (revision != gatewayConfigRevision) return@onSuccess
                    chatDao.insertAgents(discoveredAgents.map { it.toAgentEntity(gatewayConfigId) })
                }
                .onFailure { error ->
                    _uiState.update {
                        if (revision != gatewayConfigRevision) return@update it
                        it.copy(
                            setupDiscoverError = error.message ?: "Unable to load gateway discover."
                        )
                    }
                }
        }
    }

    private fun refreshAuditEvents() {
        val revision = gatewayConfigRevision
        launchConnectionScoped {
            _uiState.update {
                if (revision != gatewayConfigRevision) return@update it
                it.copy(auditLogLoading = true, auditLogError = null)
            }
            runCatching { streamProcessor.listAuditEvents(limit = 50) }
                .onSuccess { events ->
                    _uiState.update {
                        if (revision != gatewayConfigRevision) return@update it
                        it.copy(
                            auditEvents = events,
                            auditLogLoading = false,
                            auditLogError = null
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        if (revision != gatewayConfigRevision) return@update it
                        it.copy(
                            auditLogLoading = false,
                            auditLogError = error.message ?: "Unable to load audit log."
                        )
                    }
                }
        }
    }

    private fun updateGatewayApiKey(apiKey: String) {
        invalidateSetupRedemption()
        viewModelScope.launch {
            try {
                val normalizedKey = apiKey.trim()
                installGatewayCredentials(_uiState.value.gatewayBaseUrl, normalizedKey) {
                    gatewayPreferences?.setGatewayApiKeyOverride(normalizedKey)
                }
            } catch (error: Exception) {
                _uiState.update { it.copy(error = "Unable to save access key: ${error.message}") }
            }
        }
    }

    private fun updateGatewayCredentials(baseUrl: String, apiKey: String) {
        invalidateSetupRedemption()
        val normalizedUrl = GatewayUrlPolicy.normalizeBaseUrl(baseUrl)
        val normalizedKey = apiKey.trim()
        if (normalizedUrl == null) {
            _uiState.update {
                it.copy(error = "Gateway must use HTTPS (or an approved local development host).")
            }
            return
        }
        if (normalizedKey.isBlank() && !GatewayUrlPolicy.isApprovedLocalDevelopmentBaseUrl(normalizedUrl)) {
            _uiState.update { it.copy(error = "A gateway access key is required for HTTPS connections.") }
            return
        }
        _uiState.update {
            it.copy(
                isLoading = true,
                error = null,
                gatewayConnectionStatus = GatewayConnectionStatus.Unknown,
                setupDiscover = null,
                setupDiscoverError = null,
                setupHermesReady = false
            )
        }
        viewModelScope.launch {
            try {
                installGatewayCredentials(normalizedUrl, normalizedKey) {
                    gatewayPreferences?.setGatewayCredentialsOverride(normalizedUrl, normalizedKey)
                }
                _uiState.update { it.copy(isLoading = false) }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = "Unable to save gateway credentials: ${error.message}")
                }
            }
        }
    }

    private fun resetGatewayApiKey() {
        invalidateSetupRedemption()
        viewModelScope.launch {
            try {
                val currentUrl = _uiState.value.gatewayBaseUrl
                val key = if (
                    GatewayUrlPolicy.normalizeBaseUrl(currentUrl) ==
                    GatewayUrlPolicy.normalizeBaseUrl(resolvedDefaultGatewayBaseUrl)
                ) defaultGatewayApiKey else ""
                installGatewayCredentials(currentUrl, key) {
                    gatewayPreferences?.clearGatewayApiKeyOverride()
                }
            } catch (error: Exception) {
                _uiState.update { it.copy(error = "Unable to reset access key: ${error.message}") }
            }
        }
    }

    private fun connectHermesOneTap() {
        val dao = chatDao
        val revision = gatewayConfigRevision
        val gatewayConfigId = installedGatewayConfigId
        launchConnectionScoped {
            _uiState.update {
                if (revision != gatewayConfigRevision) return@update it
                it.copy(isLoading = true, error = null)
            }
            try {
                val connected = streamProcessor.connectHermesViaGateway()
                if (revision != gatewayConfigRevision) return@launchConnectionScoped
                val connectedEntity = connected.toAgentEntity(gatewayConfigId)
                runtimeAgentIds = runtimeAgentIds.orEmpty() + connected.agentId
                persistConnectedAgent(dao, connected, gatewayConfigId)
                if (revision != gatewayConfigRevision) return@launchConnectionScoped
                beginConversationTransition()
                _uiState.update { state ->
                    if (revision != gatewayConfigRevision) return@update state
                    state.copy(
                        activeAgentId = connected.agentId,
                        activeSessionId = defaultSessionId(connected.agentId),
                        availableAgents = (state.availableAgents.filterNot { it.agentId == connected.agentId } + connectedEntity)
                            .sortedBy { it.agentId },
                        isLoading = false,
                        setupHermesReady = true,
                        setupDiscover = state.setupDiscover?.copy(
                            hermes = state.setupDiscover.hermes.copy(
                                registered = true,
                                agent = connected
                            ),
                            agents = (state.setupDiscover.agents.filterNot {
                                it.agentId == connected.agentId
                            } + connected)
                        ),
                        error = null
                    )
                }
                observeSessions(connected.agentId)
                observeMessagesAndThoughts(connected.agentId, defaultSessionId(connected.agentId))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    if (revision != gatewayConfigRevision) return@update it
                    it.copy(
                        isLoading = false,
                        error = "Unable to add Hermes: ${error.message}"
                    )
                }
            }
        }
    }

    private suspend fun persistConnectedAgent(
        dao: ChatDao,
        connected: ConnectedAgentDto,
        gatewayConfigId: String
    ) {
        val now = System.currentTimeMillis()
        dao.insertAgent(connected.toAgentEntity(gatewayConfigId))
        val defaultSession = defaultSessionId(connected.agentId)
        // T4-F1: the upsert replaces the row; keep the read marker so unread counts survive.
        val previousReadAt = dao.getSession(gatewayConfigId, connected.agentId, defaultSession)?.lastReadAt
        dao.upsertSession(
            AgentSessionEntity(
                gatewayConfigId = gatewayConfigId,
                agentId = connected.agentId,
                sessionId = defaultSession,
                title = connected.name,
                summary = connected.description,
                status = "active",
                createdAt = now,
                lastActivityAt = now,
                lastReadAt = previousReadAt ?: now
            )
        )
    }

    private fun applyConnectionBundle(gatewayUrl: String, gatewayApiKey: String, agentId: String) {
        invalidateSetupRedemption()
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                applyConnectionBundleInternal(gatewayUrl, gatewayApiKey, agentId)
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = "Unable to apply connection: ${error.message}")
                }
            }
        }
    }

    private suspend fun applyConnectionBundleInternal(
        gatewayUrl: String,
        gatewayApiKey: String,
        @Suppress("UNUSED_PARAMETER") agentId: String,
        setupGeneration: Long? = null
    ) {
        val normalizedUrl = GatewayUrlPolicy.normalizeBaseUrl(gatewayUrl)
            ?: throw IllegalArgumentException(
                "Gateway must use HTTPS (or an approved local development host)."
            )
        val normalizedKey = gatewayApiKey.trim()
        if (
            normalizedKey.isBlank() &&
            !GatewayUrlPolicy.isApprovedLocalDevelopmentBaseUrl(normalizedUrl)
        ) {
            throw IllegalArgumentException("Setup did not provide a gateway access key.")
        }
        installGatewayCredentials(
            baseUrl = normalizedUrl,
            apiKey = normalizedKey,
            activationAllowed = {
                setupGeneration == null || setupGeneration == setupAttemptGeneration
            },
            persistCredentials = {
                gatewayPreferences?.setGatewayCredentialsOverride(normalizedUrl, normalizedKey)
            }
        )
        _uiState.update {
            if (setupGeneration != null && setupGeneration != setupAttemptGeneration) return@update it
            it.copy(isLoading = false, error = null)
        }
    }

    private fun applyConnectionLink(rawLink: String) {
        val parsed = ConnectionBundleParser.parsePaste(rawLink)
        if (parsed?.setupCode.isNullOrBlank()) {
            _uiState.update {
                it.copy(error = "That link does not look like an Awwal one-time setup link.")
            }
            return
        }
        _uiState.update {
            it.copy(
                isLoading = true,
                error = null,
                gatewayConnectionStatus = GatewayConnectionStatus.Unknown,
                setupDiscover = null,
                setupDiscoverError = null,
                setupHermesReady = false
            )
        }
        val generation = ++setupAttemptGeneration
        setupRedemptionJob?.cancel()
        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val redeemed = streamProcessor.redeemSetupCode(
                    code = parsed.setupCode,
                    gatewayBaseHint = parsed.gatewayUrl
                )
                if (generation != setupAttemptGeneration) return@launch
                if (
                    redeemed.gatewayId.isNotBlank() &&
                    redeemed.deviceId.isNotBlank() &&
                    redeemed.deviceToken.isNotBlank()
                ) {
                    activateDeviceCredential(
                        GatewayCredentialBundle(
                            gatewayId = redeemed.gatewayId,
                            gatewayUrl = redeemed.gatewayUrl,
                            deviceId = redeemed.deviceId,
                            deviceToken = redeemed.deviceToken,
                            scopes = redeemed.scopes,
                            agentId = redeemed.agentId,
                            connectHermes = redeemed.connectHermes
                        )
                    )
                    _uiState.update { it.copy(isLoading = false, error = null) }
                } else {
                    applyConnectionBundleInternal(
                        gatewayUrl = redeemed.gatewayUrl,
                        gatewayApiKey = redeemed.gatewayApiKey,
                        agentId = redeemed.agentId,
                        setupGeneration = generation
                    )
                }
                _uiState.update {
                    if (generation != setupAttemptGeneration) return@update it
                    it.copy(pendingConnectionLink = null)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _uiState.update {
                    if (generation != setupAttemptGeneration) return@update it
                    it.copy(isLoading = false, error = "Setup code failed: ${error.message}")
                }
            }
        }
        setupRedemptionJob = job
        job.invokeOnCompletion {
            if (setupRedemptionJob === job) setupRedemptionJob = null
        }
        job.start()
    }

    private fun stageConnectionLink(rawLink: String) {
        invalidateSetupRedemption()
        val parsed = ConnectionBundleParser.parsePaste(rawLink)
        if (parsed?.setupCode.isNullOrBlank()) {
            _uiState.update {
                it.copy(error = "That link does not contain a valid one-time setup code.")
            }
            return
        }
        _uiState.update {
            it.copy(
                pendingConnectionLink = rawLink.trim(),
                showOnboarding = true,
                setupEntryStep = 1,
                error = null
            )
        }
    }

    private fun completeOnboarding() {
        viewModelScope.launch {
            gatewayPreferences?.setOnboardingCompleted(true)
            _uiState.update {
                it.copy(
                    showOnboarding = false,
                    onboardingCompleted = true,
                    pendingConnectionLink = null,
                    setupEntryStep = 0,
                    error = null
                )
            }
        }
    }

    fun handleIntent(intent: ChatIntent) {
        when (intent) {
            is ChatIntent.Stream -> streamInteractor.handle(intent)
            is ChatIntent.Session -> sessionInteractor.handle(intent)
            is ChatIntent.Agent -> agentInteractor.handle(intent)
            is ChatIntent.Gateway -> gatewayInteractor.handle(intent)
            is ChatIntent.Vault -> vaultInteractor.handle(intent)
        }
    }

    private fun startNewSession(agentId: String) {
        if (!requireStableGateway()) return
        val dao = chatDao
        val gatewayConfigId = installedGatewayConfigId
        val revision = gatewayConfigRevision
        if (agentId.isBlank()) {
            _uiState.update { it.copy(error = "Connect an agent before starting a new chat.") }
            return
        }
        launchConnectionScoped {
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            if (agentId == HERMES_AGENT_ID && shouldUseNativeHermesSessions(agentId)) {
                _uiState.update { it.copy(isLoading = true, error = null) }
                runCatching { streamProcessor.createHermesSession("New chat") }
                    .onSuccess { remote ->
                        if (revision != gatewayConfigRevision) return@onSuccess
                        upsertHermesSession(gatewayConfigId, remote)
                        _uiState.update { it.copy(isLoading = false, error = null) }
                        switchAgent(agentId, remote.sessionId)
                    }
                    .onFailure { error ->
                        if (revision == gatewayConfigRevision) {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    error = "Unable to create a Hermes session: ${error.message ?: "Gateway unavailable"}"
                                )
                            }
                        }
                    }
                return@launchConnectionScoped
            }
            val now = System.currentTimeMillis()
            val sessionId = "session_$now"
            dao.upsertSession(
                AgentSessionEntity(
                    gatewayConfigId = gatewayConfigId,
                    agentId = agentId,
                    sessionId = sessionId,
                    title = "New chat",
                    summary = "",
                    status = "active",
                    createdAt = now,
                    lastActivityAt = now,
                    lastReadAt = now
                )
            )
            if (revision != gatewayConfigRevision || gatewayTransitionInProgress) {
                return@launchConnectionScoped
            }
            switchAgent(agentId, sessionId)
        }
    }

    private fun renameSession(agentId: String, sessionId: String, title: String) {
        if (!requireStableGateway()) return
        val dao = chatDao
        val gatewayConfigId = installedGatewayConfigId
        val revision = gatewayConfigRevision
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.isBlank()) return
        launchConnectionScoped {
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            dao.renameSession(gatewayConfigId, agentId, sessionId, cleanTitle)
        }
    }

    private fun deleteSession(agentId: String, sessionId: String) {
        if (!requireStableGateway()) return
        val dao = chatDao
        val gatewayConfigId = installedGatewayConfigId
        val revision = gatewayConfigRevision
        val wasActive =
            _uiState.value.activeAgentId == agentId &&
                _uiState.value.activeSessionId == sessionId
        launchConnectionScoped {
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            val session = dao.getSession(gatewayConfigId, agentId, sessionId)
            if (session?.canDelete == false) {
                _uiState.update {
                    it.copy(error = "This conversation belongs to ${sessionSourceLabel(session.source)} and cannot be deleted from Awwal.")
                }
                return@launchConnectionScoped
            }
            cancelPendingRetryWork(
                dao.getPendingMessageIdsForSession(gatewayConfigId, agentId, sessionId)
            )
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            val cancellationJob = if (wasActive) {
                beginConversationTransition()
            } else {
                null
            }
            cancellationJob?.join()
            cancelPendingRetryWork(
                dao.getPendingMessageIdsForSession(gatewayConfigId, agentId, sessionId)
            )
            if (revision != gatewayConfigRevision || gatewayTransitionInProgress) {
                return@launchConnectionScoped
            }
            dao.deleteSessionData(gatewayConfigId, agentId, sessionId)
            surfaceKey(gatewayConfigId, agentId, sessionId)?.let { surfaceEvents?.onConversationDeleted(it) }
            if (revision != gatewayConfigRevision || gatewayTransitionInProgress) {
                return@launchConnectionScoped
            }
            _uiState.update { state ->
                if (revision != gatewayConfigRevision) return@update state
                state.copy(composerDrafts = state.composerDrafts - conversationDraftKey(agentId, sessionId))
            }
            if (dao.getSessionsForAgent(gatewayConfigId, agentId).first().isEmpty()) {
                val now = System.currentTimeMillis()
                val agent = dao.getAgents(gatewayConfigId).first().firstOrNull { it.agentId == agentId }
                dao.upsertSession(
                    AgentSessionEntity(
                        gatewayConfigId = gatewayConfigId,
                        agentId = agentId,
                        sessionId = defaultSessionId(agentId),
                        title = agent?.name ?: "New chat",
                        summary = "",
                        status = "active",
                        createdAt = now,
                        lastActivityAt = now,
                        lastReadAt = now
                    )
                )
            }
        }
    }

    private fun retryFailedMessages() {
        if (!requireStableGateway()) return
        val dao = chatDao
        val revision = gatewayConfigRevision
        val gatewayConfigId = installedGatewayConfigId
        viewModelScope.launch {
            if (revision != gatewayConfigRevision || gatewayTransitionInProgress) return@launch
            val state = _uiState.value
            val message = dao.getRetryableUserMessages(gatewayConfigId).firstOrNull {
                it.agentId == state.activeAgentId && it.sessionId == state.activeSessionId
            }
            if (revision != gatewayConfigRevision || gatewayTransitionInProgress) return@launch
            if (message == null) {
                _uiState.update { it.copy(error = "No queued or failed messages in this conversation.") }
                return@launch
            }
            retryMessage(message.id)
        }
    }

    private fun applySharedContent(text: String, attachment: InputAttachment?, target: ShareTarget? = null) {
        _uiState.update {
            it.copy(
                pendingShareText = text.takeIf { value -> value.isNotBlank() },
                pendingShareAttachment = attachment,
                pendingShareTarget = target?.takeIf { _ -> text.isNotBlank() || attachment != null },
                error = null
            )
        }
    }

    private fun clearPendingShare() {
        _uiState.update {
            it.copy(pendingShareText = null, pendingShareAttachment = null, pendingShareTarget = null)
        }
    }

    private fun updateComposerDraft(agentId: String, sessionId: String, text: String) {
        _uiState.update { state ->
            val draftKey = conversationDraftKey(agentId, sessionId)
            val updated = if (text.isEmpty()) {
                state.composerDrafts - draftKey
            } else {
                (state.composerDrafts - draftKey) + (draftKey to text.take(12_000))
            }
            state.copy(
                composerDrafts = if (updated.size <= 24) {
                    updated
                } else {
                    updated.entries.toList().takeLast(24).associate { entry -> entry.key to entry.value }
                }
            )
        }
        composerDraftStore?.let { store ->
            draftPersistenceJob?.cancel()
            draftPersistenceJob = viewModelScope.launch {
                kotlinx.coroutines.delay(250)
                // Never save before the persisted drafts were merged in: `save` replaces the whole
                // map, so an early save would erase every other conversation's draft on disk.
                _uiState.first { it.composerDraftsLoaded }
                store.save(_uiState.value.composerDrafts)
            }
        }
        requestCommandCompletions(agentId, sessionId, text)
    }

    private fun requestCommandCompletions(agentId: String, sessionId: String, text: String) {
        commandCompletionJob?.cancel()
        val query = text.take(12_000)
        if (!query.trimStart().startsWith('/') || agentId != _uiState.value.activeAgentId) {
            _uiState.update { it.copy(commandCompletions = emptyList(), commandCompletionReplaceFrom = 0) }
            return
        }
        val revision = gatewayConfigRevision
        commandCompletionJob = viewModelScope.launch {
            delay(150)
            val response = runCatching {
                streamProcessor.completeAgentCommand(agentId, sessionId, query)
            }.getOrElse {
                if (revision == gatewayConfigRevision) {
                    _uiState.update { it.copy(commandCompletions = emptyList(), commandCompletionReplaceFrom = 0) }
                }
                return@launch
            }
            if (
                revision == gatewayConfigRevision &&
                _uiState.value.activeAgentId == agentId &&
                _uiState.value.activeSessionId == sessionId
            ) {
                _uiState.update {
                    it.copy(
                        commandCompletions = response.items.map { item ->
                            CommandCompletionUi(item.text, item.display, item.description)
                        },
                        commandCompletionReplaceFrom = response.replaceFrom.coerceIn(0, query.length)
                    )
                }
            }
        }
    }

    private fun deleteMessage(messageId: Int) {
        if (!requireStableGateway()) return
        val dao = chatDao
        val gatewayConfigId = installedGatewayConfigId
        val revision = gatewayConfigRevision
        if (messageId <= 0) return
        launchConnectionScoped {
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            if (activeDeliveryMessageId == messageId) {
                cancelStreaming()?.join()
            }
            retryWorkCanceller?.invoke(messageId)
            if (revision != gatewayConfigRevision || gatewayTransitionInProgress) {
                return@launchConnectionScoped
            }
            dao.deleteMessage(messageId, gatewayConfigId)
            _uiState.update {
                if (revision != gatewayConfigRevision) return@update it
                it.copy(error = null)
            }
        }
    }

    private fun retryMessage(messageId: Int) {
        if (!requireStableGateway()) return
        val dao = chatDao
        val revision = gatewayConfigRevision
        val gatewayConfigId = installedGatewayConfigId
        viewModelScope.launch {
            if (revision != gatewayConfigRevision || gatewayTransitionInProgress) return@launch
            val message = dao.getMessageById(messageId, gatewayConfigId)
            val prompt = message?.textContent?.trim().orEmpty()
            if (
                revision != gatewayConfigRevision ||
                gatewayTransitionInProgress
            ) return@launch
            if (
                message == null ||
                message.senderType != "USER" ||
                message.deliveryStatus !in setOf("failed", "queued") ||
                prompt.isBlank()
            ) {
                _uiState.update { it.copy(error = "Unable to retry this message.") }
                return@launch
            }
            if (
                dao !== NoOpChatDao &&
                _uiState.value.availableAgents.none { it.agentId == message.agentId }
            ) {
                _uiState.update { it.copy(error = "Reconnect this agent before retrying the message.") }
                return@launch
            }
            retryWorkCanceller?.invoke(message.id)
            if (revision != gatewayConfigRevision || gatewayTransitionInProgress) return@launch
            val claimTimestamp = System.currentTimeMillis()
            if (
                dao.claimMessageForRetry(
                    messageId = message.id,
                    gatewayConfigId = gatewayConfigId,
                    timestamp = claimTimestamp
                ) != 1
            ) {
                _uiState.update { it.copy(error = "This message is already being retried.") }
                return@launch
            }
            switchAgent(message.agentId, message.sessionId)
            if (revision != gatewayConfigRevision || gatewayTransitionInProgress) {
                dao.releaseRetryClaim(message.id, gatewayConfigId, claimTimestamp, System.currentTimeMillis())
                return@launch
            }
            if (
                !startAgentTask(
                    prompt = prompt,
                    retryMessageId = message.id,
                    retryClaimUpdatedAt = claimTimestamp
                )
            ) {
                dao.releaseRetryClaim(message.id, gatewayConfigId, claimTimestamp, System.currentTimeMillis())
            }
        }
    }

    private fun retryRun(messageId: Int) {
        if (!requireStableGateway() || messageId <= 0) return
        val revision = gatewayConfigRevision
        val gatewayConfigId = installedGatewayConfigId
        viewModelScope.launch {
            streamingJob?.takeIf { it.isActive }?.join()
            val message = chatDao.getMessageById(messageId, gatewayConfigId)
            val prompt = message?.textContent?.trim().orEmpty()
            if (
                revision != gatewayConfigRevision ||
                gatewayTransitionInProgress ||
                message == null ||
                message.senderType != "USER" ||
                prompt.isBlank()
            ) {
                _uiState.update { it.copy(error = "Unable to retry this run.") }
                return@launch
            }
            if (_uiState.value.activeAgentId != message.agentId || _uiState.value.activeSessionId != message.sessionId) {
                switchAgent(message.agentId, message.sessionId)
            }
            startAgentTask(prompt, preserveComposerDraft = true)
        }
    }

    private fun checkRun(messageId: Int) {
        if (!requireStableGateway() || messageId <= 0) return
        val gatewayConfigId = installedGatewayConfigId
        viewModelScope.launch {
            val run = chatDao.getAgentRunForMessage(messageId, gatewayConfigId)
            if (run?.runId.isNullOrBlank() || run.phase != "RECONNECTING") {
                _uiState.update { it.copy(error = "This run is no longer waiting to reconnect.") }
                return@launch
            }
            resumePersistedAgentRun(gatewayConfigId, targetLocalRunId = run.localRunId)
        }
    }

    private fun sendMessage(prompt: String, attachments: List<InputAttachment>) {
        if (requiresFreshNativeHermesSession()) {
            prepareFreshNativeHermesSession { session ->
                startAgentTask(
                    prompt = prompt,
                    attachments = attachments,
                    targetAgentId = session.agentId,
                    targetSessionId = session.sessionId
                )
            }
        } else {
            startAgentTask(prompt, attachments)
        }
    }

    private fun executeCommand(
        rawText: String,
        command: InputCommandChip,
        args: Map<String, String>
    ) {
        when (command.surface.lowercase()) {
            "new_session" -> startNewSession(_uiState.value.activeAgentId)
            "session_picker" -> _uiState.update { it.copy(showSessionPicker = true) }
            "unavailable" -> _uiState.update {
                it.copy(error = command.description.ifBlank { "This command is unavailable on mobile." })
            }
            else -> {
                if (requiresFreshNativeHermesSession()) {
                    prepareFreshNativeHermesSession { session ->
                        executeSlashCommand(
                            rawText,
                            command,
                            args,
                            targetAgentId = session.agentId,
                            targetSessionId = session.sessionId
                        )
                    }
                } else {
                    executeSlashCommand(rawText, command, args)
                }
            }
        }
    }

    private fun requiresFreshNativeHermesSession(): Boolean {
        val state = _uiState.value
        if (!shouldUseNativeHermesSessions(state.activeAgentId)) return false
        return state.availableSessions.firstOrNull {
            it.agentId == state.activeAgentId && it.sessionId == state.activeSessionId
        }?.isRemote != true
    }

    private fun shouldUseNativeHermesSessions(agentId: String): Boolean =
        agentId == HERMES_AGENT_ID &&
            _uiState.value.availableAgents.runtimeCapabilitiesFor(agentId).sessions

    private fun prepareFreshNativeHermesSession(afterCreate: (HermesSessionDto) -> Unit) {
        if (nativeSessionPreparationJob?.isActive == true) {
            _uiState.update { it.copy(error = "A new Hermes session is already being prepared.") }
            return
        }
        val revision = gatewayConfigRevision
        val gatewayConfigId = installedGatewayConfigId
        nativeSessionPreparationJob = launchConnectionScoped {
            _uiState.update { it.copy(isLoading = true, error = null) }
            runCatching { streamProcessor.createHermesSession("New chat") }
                .onSuccess { session ->
                    if (revision != gatewayConfigRevision) return@onSuccess
                    upsertHermesSession(gatewayConfigId, session)
                    switchAgent(HERMES_AGENT_ID, session.sessionId)
                    _uiState.update { it.copy(isLoading = false, error = null) }
                    afterCreate(session)
                }
                .onFailure { error ->
                    if (revision == gatewayConfigRevision) {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                error = "A fresh Hermes session is required before sending: ${error.message ?: "Gateway unavailable"}"
                            )
                        }
                    }
                }
        }
    }

    private fun startAgentTask(
        prompt: String,
        attachments: List<InputAttachment> = emptyList(),
        retryMessageId: Int? = null,
        retryClaimUpdatedAt: Long? = null,
        preserveComposerDraft: Boolean = false,
        targetAgentId: String? = null,
        targetSessionId: String? = null
    ): Boolean {
        newRunBlockReason()?.let { reason ->
            _uiState.update { it.copy(error = reason) }
            return false
        }
        // T6-F2 defensive gate for sends that bypass the composer (suggestions, shares).
        val cooldownRemaining = activeSendCooldownMillis()
        if (cooldownRemaining > 0L) {
            _uiState.update { it.copy(error = connectionMessages.sendCooldownGate(cooldownRemaining)) }
            return false
        }
        if (!requireConnectedActiveAgent()) return false
        if (streamingJob?.isActive == true || cancellationJob?.isActive == true) {
            _uiState.update {
                it.copy(error = "Finish or stop the current run before sending another message.")
            }
            return false
        }
        val taskState = _uiState.value
        val currentAgentId = targetAgentId ?: taskState.activeAgentId
        val currentSessionId = targetSessionId ?: taskState.activeSessionId
        val gatewayConfigId = installedGatewayConfigId
        val gatewayBaseUrl = installedGatewayBaseUrl
        val conversationRevision = activeConversationRevision
        if (retryMessageId == null && !preserveComposerDraft) {
            updateComposerDraft(currentAgentId, currentSessionId, "")
        }
        val runId = ++streamingRunId
        completingRunId = null
        val deliveryClaim = java.util.concurrent.atomic.AtomicLong(
            retryClaimUpdatedAt ?: NO_DELIVERY_CLAIM
        )
        activeDeliveryMessageId = retryMessageId
        activeDeliveryClaim = deliveryClaim
        _uiState.update { state ->
            state.copy(
                runActivity = null,
                activeGenerativeUi = null,
                activeRunId = null,
                streamingText = "",
                streamingState = StreamingState.Loading,
                isLoading = true,
                error = null
            )
        }
        streamingJob = viewModelScope.launch {
            val streamBuffer = StringBuilder()
            val runSteps = mutableListOf<ThoughtFramePayload>()
            var deliveryMessageId: Int? = retryMessageId
            var localRunId: String? = null
            var upstreamRunId: String? = null
            var remoteAssistantMessageId: String? = null
            var terminalRunPhase: String? = null
            var streamClientRequestId: String? = null
            var lastUiFlushAt = 0L
            // TEXT frames are throttled, so show the held tail before a tool step or approval appears.
            fun flushStreamingText() {
                val text = streamBuffer.toString()
                if (text.isEmpty() || streamingRunId != runId) return
                _uiState.update { state ->
                    if (state.streamingText == text) state
                    else state.copy(streamingText = text, streamingState = StreamingState.Streaming(text))
                }
            }
            var lastPersistenceFlushAt = 0L
            if (attachments.isNotEmpty() && prompt.isBlank()) {
                val attachmentNotice = "Attachments are not uploaded to the connected agent yet. Add message text or wait for gateway upload support."
                if (chatDao !== NoOpChatDao) {
                    val timestamp = System.currentTimeMillis()
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            gatewayConfigId = gatewayConfigId,
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "AGENT",
                            textContent = attachmentNotice,
                            cardId = null,
                            cardSchema = null,
                            timestamp = timestamp
                        )
                    )
                    touchSession(gatewayConfigId, currentAgentId, currentSessionId, attachmentNotice, timestamp)
                } else {
                    _uiState.update { state ->
                        state.copy(messages = state.messages + ChatMessage.AgentText(attachmentNotice))
                    }
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        streamingText = "",
                        streamingState = StreamingState.Done(attachmentNotice),
                        error = null
                    )
                }
                if (streamingRunId == runId) {
                    activeDeliveryMessageId = null
                    activeDeliveryClaim = null
                }
                return@launch
            }
            if (chatDao !== NoOpChatDao) {
                val userMessageTimestamp = System.currentTimeMillis()
                val clientRequestId = if (retryMessageId == null) {
                    "${currentAgentId}_${currentSessionId}_${java.util.UUID.randomUUID()}"
                } else {
                    null
                }
                try {
                    deliveryMessageId = retryMessageId ?: chatDao.insertMessage(
                        ChatMessageEntity(
                            gatewayConfigId = gatewayConfigId,
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "USER",
                            textContent = prompt,
                            cardId = null,
                            cardSchema = null,
                            timestamp = userMessageTimestamp,
                            deliveryStatus = "sending",
                            clientRequestId = clientRequestId.orEmpty()
                        )
                    ).toInt()
                    deliveryClaim.set(retryClaimUpdatedAt ?: userMessageTimestamp)
                    activeDeliveryMessageId = deliveryMessageId
                    activeDeliveryClaim = deliveryClaim
                    val persistedDeliveryMessageId = requireNotNull(deliveryMessageId)
                    val persistedMessage = chatDao.getMessageById(persistedDeliveryMessageId, gatewayConfigId)
                        ?: error("Outgoing message was not persisted.")
                    streamClientRequestId = persistedMessage.clientRequestId.takeIf { it.isNotBlank() }
                    val existingRun = chatDao.getAgentRunForMessage(persistedDeliveryMessageId, gatewayConfigId)
                    if (existingRun == null) {
                        val stableRunId = persistedMessage.clientRequestId.ifBlank { java.util.UUID.randomUUID().toString() }
                        chatDao.insertAgentRun(
                            AgentRunEntity(
                                localRunId = stableRunId,
                                clientRequestId = persistedMessage.clientRequestId.ifBlank { stableRunId },
                                messageId = persistedDeliveryMessageId,
                                gatewayConfigId = gatewayConfigId,
                                agentId = currentAgentId,
                                sessionId = currentSessionId,
                                phase = "SUBMITTING",
                                startedAt = userMessageTimestamp,
                                updatedAt = userMessageTimestamp,
                                currentActivity = "Submitting to agent"
                            )
                        )
                        localRunId = stableRunId
                    } else {
                        localRunId = existingRun.localRunId
                        chatDao.restartAgentRun(existingRun.localRunId, userMessageTimestamp)
                    }
                    touchSession(gatewayConfigId, currentAgentId, currentSessionId, prompt, userMessageTimestamp)
                    reportUserMessageSent(gatewayConfigId, currentAgentId, currentSessionId)
                } catch (error: CancellationException) {
                    if (clientRequestId != null) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                            val orphan = chatDao.getMessageByClientRequestId(gatewayConfigId, clientRequestId)
                            if (
                                orphan != null &&
                                chatDao.requeueMessageAfterFailure(
                                    messageId = orphan.id,
                                    gatewayConfigId = gatewayConfigId,
                                    claimedAt = userMessageTimestamp,
                                    timestamp = System.currentTimeMillis()
                                ) == 1
                            ) {
                                retryScheduler?.invoke(orphan.id, gatewayBaseUrl, gatewayConfigId)
                            }
                        }
                    }
                    if (streamingRunId == runId) {
                        activeDeliveryMessageId = null
                        activeDeliveryClaim = null
                    }
                    throw error
                }
            } else {
                // Optimistically update conversation history with user message
                _uiState.update { state ->
                    state.copy(
                        messages = state.messages + ChatMessage.User(prompt),
                        runActivity = RunActivityUiState(
                            stableId = "ephemeral-$runId",
                            messageId = retryMessageId ?: 0,
                            phase = RunPhaseUi.SUBMITTING,
                            headline = "Submitting to Hermes",
                            startedAt = System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }

            if (attachments.isNotEmpty()) {
                val attachmentNotice = "Attachments are not supported for upload in this client yet. Remove the selected files to send this message."
                if (chatDao !== NoOpChatDao) {
                    val timestamp = System.currentTimeMillis()
                    deliveryMessageId?.let { messageId ->
                        chatDao.updateMessageDeliveryStatus(
                            messageId = messageId,
                            gatewayConfigId = gatewayConfigId,
                            status = "failed",
                            timestamp = timestamp
                        )
                        retryWorkCanceller?.invoke(messageId)
                    }
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            gatewayConfigId = gatewayConfigId,
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "AGENT",
                            textContent = attachmentNotice,
                            cardId = null,
                            cardSchema = null,
                            timestamp = timestamp
                        )
                    )
                    touchSession(gatewayConfigId, currentAgentId, currentSessionId, attachmentNotice, timestamp)
                } else {
                    _uiState.update { state ->
                        state.copy(messages = state.messages + ChatMessage.AgentText(attachmentNotice))
                    }
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        streamingText = "",
                        streamingState = StreamingState.Done(attachmentNotice),
                        error = attachmentNotice
                    )
                }
                if (streamingRunId == runId) {
                    activeDeliveryMessageId = null
                    activeDeliveryClaim = null
                }
                return@launch
            }

            val heartbeatMessageId = deliveryMessageId
            val deliveryOwnerJob = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
            val deliveryHeartbeatJob = if (
                chatDao !== NoOpChatDao &&
                heartbeatMessageId != null &&
                deliveryClaim.get() != NO_DELIVERY_CLAIM
            ) {
                viewModelScope.launch {
                    while (kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive == true) {
                        kotlinx.coroutines.delay(DELIVERY_CLAIM_HEARTBEAT_MILLIS)
                        val claimedAt = deliveryClaim.get()
                        if (claimedAt == NO_DELIVERY_CLAIM) return@launch
                        val renewedAt = System.currentTimeMillis()
                        val renewed = kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                            if (
                                chatDao.renewMessageClaim(
                                    messageId = heartbeatMessageId,
                                    gatewayConfigId = gatewayConfigId,
                                    claimedAt = claimedAt,
                                    renewedAt = renewedAt
                                ) == 1
                            ) {
                                deliveryClaim.set(renewedAt)
                                true
                            } else {
                                false
                            }
                        }
                        if (!renewed) {
                            deliveryOwnerJob?.cancel(
                                CancellationException("Delivery lease was superseded.")
                            )
                            return@launch
                        }
                    }
                }
            } else {
                null
            }
            suspend fun stopDeliveryHeartbeat() {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    deliveryHeartbeatJob?.cancel()
                    deliveryHeartbeatJob?.join()
                }
            }
            suspend fun acceptUpstreamRun(
                candidateRunId: String?,
                activity: String,
                acceptedAt: Long
            ) {
                val normalizedRunId = candidateRunId?.trim().orEmpty()
                if (normalizedRunId.isBlank() || upstreamRunId != null) return
                if (chatDao !== NoOpChatDao) {
                    val messageId = deliveryMessageId
                    val claimedAt = deliveryClaim.get().takeUnless { it == NO_DELIVERY_CLAIM }
                    val ledgerId = localRunId
                    if (messageId == null || claimedAt == null || ledgerId == null) {
                        throw CancellationException("Delivery lease is no longer available.")
                    }
                    val accepted = chatDao.acceptAgentRun(
                        localRunId = ledgerId,
                        upstreamRunId = normalizedRunId,
                        messageId = messageId,
                        gatewayConfigId = gatewayConfigId,
                        deliveryClaimUpdatedAt = claimedAt,
                        acceptedAt = acceptedAt,
                        currentActivity = activity,
                        activityStepsJson = Json.encodeToString(runSteps),
                        partialResponse = streamBuffer.toString()
                    )
                    if (!accepted) throw CancellationException("Delivery lease was superseded.")
                    deliveryClaim.set(acceptedAt)
                    retryWorkCanceller?.invoke(messageId)
                }
                upstreamRunId = normalizedRunId
            }

            try {
                streamProcessor.streamAgentEventsResumable(
                    prompt,
                    currentAgentId,
                    currentSessionId,
                    clientRequestId = streamClientRequestId,
                    connectivity = connectivityObserver
                )
                    .onEach { event ->
                        if (streamingRunId != runId) return@onEach
                        if (event is com.universal.messenger.network.GatewayStreamEvent.Frame) {
                            streamConnection.onFrame(runId)
                        } else {
                            streamConnection.onEvent(runId, event)
                        }
                    }
                    .filterIsInstance<com.universal.messenger.network.GatewayStreamEvent.Frame>()
                    .map { it.frame }
                    .collect { frame ->
                    when (frame.type) {
                        FrameType.TEXT_FRAME -> {
                            val textPayload = Json.decodeFromJsonElement<TextFramePayload>(frame.payload)
                            if (streamingRunId == runId) {
                                (textPayload.remoteMessageId ?: textPayload.messageId)
                                    ?.trim()?.takeIf { it.isNotEmpty() }?.let {
                                    remoteAssistantMessageId = it
                                }
                                streamBuffer.append(textPayload.text)
                                val now = System.currentTimeMillis()
                                acceptUpstreamRun(
                                    candidateRunId = textPayload.runId,
                                    activity = runSteps.lastOrNull()?.activity ?: "Hermes is responding",
                                    acceptedAt = now
                                )
                                if (now - lastUiFlushAt >= STREAM_UI_FLUSH_MILLIS) {
                                    val nextText = streamBuffer.toString()
                                    lastUiFlushAt = now
                                    _uiState.update { state ->
                                        state.copy(
                                            streamingText = nextText,
                                            streamingState = StreamingState.Streaming(nextText),
                                            activeRunId = textPayload.runId ?: state.activeRunId,
                                            isLoading = false
                                        )
                                    }
                                }
                                if (now - lastPersistenceFlushAt >= RUN_PERSISTENCE_FLUSH_MILLIS) {
                                    localRunId?.let { ledgerId ->
                                        chatDao.updateAgentRunProgress(
                                            localRunId = ledgerId,
                                            runId = upstreamRunId,
                                            phase = "RUNNING",
                                            currentActivity = runSteps.lastOrNull()?.activity ?: "Hermes is responding",
                                            activityStepsJson = Json.encodeToString(runSteps),
                                            partialResponse = streamBuffer.toString(),
                                            terminalError = null,
                                            updatedAt = now
                                        )
                                    }
                                    lastPersistenceFlushAt = now
                                }
                            }
                        }
                        FrameType.THOUGHT_FRAME -> {
                            flushStreamingText()
                            val thoughtPayload = Json.decodeFromJsonElement<ThoughtFramePayload>(frame.payload)
                            thoughtPayload.remoteMessageId?.trim()?.takeIf { it.isNotEmpty() }?.let { remoteId ->
                                deliveryMessageId?.let { localMessageId ->
                                    runCatching { chatDao.linkRemoteMessageId(localMessageId, remoteId) }
                                }
                            }
                            val isTerminalThought = thoughtPayload.state in setOf("SUCCESS", "FAILED", "CANCELLED")
                            val thoughtTimestamp = System.currentTimeMillis()
                            val persistedThought = thoughtPayload.copy(
                                timestampMillis = thoughtPayload.timestampMillis ?: thoughtTimestamp
                            )
                            runSteps.upsertRunStep(persistedThought)
                            terminalRunPhase = when (thoughtPayload.state) {
                                "SUCCESS" -> "COMPLETED"
                                "FAILED" -> "FAILED"
                                "CANCELLED" -> "STOPPED"
                                else -> terminalRunPhase
                            }
                            acceptUpstreamRun(
                                candidateRunId = thoughtPayload.runId,
                                activity = thoughtPayload.activity,
                                acceptedAt = thoughtTimestamp
                            )
                            localRunId?.let { ledgerId ->
                                chatDao.updateAgentRunProgress(
                                    localRunId = ledgerId,
                                    runId = upstreamRunId,
                                    phase = when (thoughtPayload.state) {
                                        "WAITING_APPROVAL" -> "WAITING_APPROVAL"
                                        else -> "RUNNING"
                                    },
                                    currentActivity = thoughtPayload.activity,
                                    activityStepsJson = Json.encodeToString(runSteps),
                                    partialResponse = streamBuffer.toString(),
                                    terminalError = thoughtPayload.thought.takeIf { thoughtPayload.state == "FAILED" },
                                    updatedAt = thoughtTimestamp
                                )
                            }
                            if (chatDao !== NoOpChatDao) {
                                chatDao.insertThought(
                                    ThoughtEntity(
                                        gatewayConfigId = gatewayConfigId,
                                        agentId = currentAgentId,
                                        sessionId = currentSessionId,
                                        state = thoughtPayload.state,
                                        activity = thoughtPayload.activity,
                                        thought = thoughtPayload.thought,
                                        connector = thoughtPayload.connector,
                                        category = thoughtPayload.category,
                                        runId = thoughtPayload.runId,
                                        eventId = thoughtPayload.eventId,
                                        toolName = thoughtPayload.toolName,
                                        status = thoughtPayload.status,
                                        durationMs = thoughtPayload.durationMs,
                                        timestamp = thoughtTimestamp
                                    )
                                )
                                _uiState.update { state ->
                                    state.copy(
                                        activeRunId = if (isTerminalThought) null else thoughtPayload.runId ?: state.activeRunId,
                                        isLoading = thoughtPayload.state == "RUNNING"
                                    )
                                }
                            } else {
                                _uiState.update { state ->
                                    val phase = when (thoughtPayload.state) {
                                        "SUCCESS" -> RunPhaseUi.COMPLETED
                                        "FAILED" -> RunPhaseUi.FAILED
                                        "CANCELLED" -> RunPhaseUi.STOPPED
                                        "WAITING_APPROVAL" -> RunPhaseUi.WAITING_APPROVAL
                                        else -> RunPhaseUi.RUNNING
                                    }
                                    val currentRun = state.runActivity
                                    state.copy(
                                        runActivity = (currentRun ?: RunActivityUiState(
                                            stableId = "ephemeral-$runId",
                                            messageId = retryMessageId ?: 0,
                                            phase = phase,
                                            headline = thoughtPayload.activity,
                                            startedAt = thoughtTimestamp,
                                            updatedAt = thoughtTimestamp
                                        )).copy(
                                            phase = phase,
                                            headline = thoughtPayload.activity,
                                            updatedAt = thoughtTimestamp,
                                            completedAt = thoughtTimestamp.takeIf {
                                                phase in setOf(RunPhaseUi.COMPLETED, RunPhaseUi.FAILED, RunPhaseUi.STOPPED)
                                            },
                                            steps = runSteps.map { it.toRunStepUi() },
                                            error = thoughtPayload.thought.takeIf { phase == RunPhaseUi.FAILED }
                                        ),
                                        activeRunId = if (isTerminalThought) null else thoughtPayload.runId ?: state.activeRunId,
                                        isLoading = thoughtPayload.state == "RUNNING"
                                    )
                                }
                            }
                        }
                        FrameType.UI_FRAME -> {
                            flushStreamingText()
                            val uiPayload = Json.decodeFromJsonElement<UiFramePayload>(frame.payload)
                            if (chatDao !== NoOpChatDao) {
                                chatDao.insertMessage(
                                    ChatMessageEntity(
                                        gatewayConfigId = gatewayConfigId,
                                        agentId = currentAgentId,
                                        sessionId = currentSessionId,
                                        senderType = "UI",
                                        textContent = null,
                                        cardId = uiPayload.cardId,
                                        cardSchema = uiPayload.schema.toString(),
                                        timestamp = System.currentTimeMillis()
                                    )
                                )
                                _uiState.update { state ->
                                    state.copy(activeGenerativeUi = uiPayload.schema)
                                }
                            } else {
                                _uiState.update { state ->
                                    state.copy(
                                        activeGenerativeUi = uiPayload.schema,
                                        messages = state.messages + ChatMessage.GenerativeUiCard(
                                            cardId = uiPayload.cardId,
                                            schema = uiPayload.schema
                                        )
                                    )
                                }
                            }
                        }
                        FrameType.ACTION_FRAME -> {
                            flushStreamingText()
                            val actionPayload = Json.decodeFromJsonElement<ActionFramePayload>(frame.payload)
                            if (actionPayload.isApprovalRequest()) {
                                val approvalTimestamp = System.currentTimeMillis()
                                val pendingApproval = actionFrameToPendingApproval(
                                    actionPayload = actionPayload,
                                    agentId = currentAgentId,
                                    sessionId = currentSessionId,
                                    requestedAt = approvalTimestamp
                                )
                                acceptUpstreamRun(
                                    candidateRunId = actionPayload.runId,
                                    activity = pendingApproval.title,
                                    acceptedAt = approvalTimestamp
                                )
                                val approvalStep = pendingApproval.toApprovalRunStep(
                                    runId = actionPayload.runId ?: upstreamRunId,
                                    timestamp = approvalTimestamp
                                )
                                runSteps.upsertRunStep(approvalStep)
                                localRunId?.let { ledgerId ->
                                    chatDao.updateAgentRunProgress(
                                        localRunId = ledgerId,
                                        runId = upstreamRunId,
                                        phase = "WAITING_APPROVAL",
                                        currentActivity = pendingApproval.title,
                                        activityStepsJson = Json.encodeToString(runSteps),
                                        partialResponse = streamBuffer.toString(),
                                        terminalError = null,
                                        updatedAt = approvalTimestamp
                                    )
                                }
                                if (chatDao !== NoOpChatDao) {
                                    chatDao.insertThought(
                                        ThoughtEntity(
                                            gatewayConfigId = gatewayConfigId,
                                            agentId = currentAgentId,
                                            sessionId = currentSessionId,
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
                                            timestamp = approvalTimestamp
                                        )
                                    )
                                }
                                reportApprovalRequested(
                                    gatewayConfigId,
                                    currentAgentId,
                                    currentSessionId,
                                    pendingApproval.title,
                                    approvalTimestamp
                                )
                                _uiState.update { state ->
                                    state.copy(
                                        activeRunId = actionPayload.runId ?: state.activeRunId,
                                        pendingActionApproval = pendingApproval,
                                        isLoading = false
                                    )
                                }
                            } else {
                                val actionText = "Action ${actionPayload.actionId}: ${actionPayload.status}"
                                if (chatDao !== NoOpChatDao) {
                                    val timestamp = System.currentTimeMillis()
                                    chatDao.insertMessage(
                                        ChatMessageEntity(
                                            gatewayConfigId = gatewayConfigId,
                                            agentId = currentAgentId,
                                            sessionId = currentSessionId,
                                            senderType = "AGENT",
                                            textContent = actionText,
                                            cardId = null,
                                            cardSchema = null,
                                            timestamp = timestamp
                                        )
                                    )
                                    touchSession(gatewayConfigId, currentAgentId, currentSessionId, actionText, timestamp)
                                } else {
                                    _uiState.update { state ->
                                        state.copy(messages = state.messages + ChatMessage.AgentText(actionText))
                                    }
                                }
                            }
                        }
                    }
                }
                if (upstreamRunId != null && terminalRunPhase == null) {
                    error("Hermes event stream ended before the run reached a terminal state.")
                }
            } catch (e: CancellationException) {
                stopDeliveryHeartbeat()
                throw e
            } catch (e: Exception) {
                stopDeliveryHeartbeat()
                Log.e("ChatViewModel", "Error streaming agent events: ${e.message}")
                val messageId = deliveryMessageId
                val claimUpdatedAt = deliveryClaim.get().takeUnless { it == NO_DELIVERY_CLAIM }
                val acknowledgedRunId = upstreamRunId
                if (acknowledgedRunId != null && messageId != null && claimUpdatedAt != null) {
                    val partialText = streamBuffer.toString().trim()
                    val reconnectTimestamp = System.currentTimeMillis()
                    localRunId?.let { ledgerId ->
                        chatDao.updateAgentRunProgress(
                            localRunId = ledgerId,
                            runId = acknowledgedRunId,
                            phase = "RECONNECTING",
                            currentActivity = "Reconnecting to Hermes run",
                            activityStepsJson = Json.encodeToString(runSteps),
                            partialResponse = partialText,
                            terminalError = null,
                            updatedAt = reconnectTimestamp
                        )
                    }
                    _uiState.update { state ->
                        state.copy(
                            error = null,
                            streamingState = StreamingState.Streaming(partialText),
                            streamingText = partialText,
                            activeRunId = acknowledgedRunId,
                            isLoading = true
                        )
                    }
                    val recovered = pollAcceptedRun(acknowledgedRunId, currentAgentId)
                    when (recovered?.status?.lowercase()) {
                        "completed", "succeeded", "success" -> {
                            recovered.output?.takeIf { it.isNotBlank() }?.let { output ->
                                streamBuffer.clear()
                                streamBuffer.append(output)
                            }
                            terminalRunPhase = "COMPLETED"
                            if (chatDao !== NoOpChatDao) {
                                chatDao.insertThought(
                                    ThoughtEntity(
                                        gatewayConfigId = gatewayConfigId,
                                        agentId = currentAgentId,
                                        sessionId = currentSessionId,
                                        state = "SUCCESS",
                                        activity = "Hermes run completed",
                                        thought = "Recovered the final response from the existing VPS run.",
                                        connector = "hermes_gateway",
                                        timestamp = System.currentTimeMillis()
                                    )
                                )
                            }
                        }
                        "failed", "cancelled", "canceled", "stopped" -> {
                            val terminalPhase = if (recovered.status.lowercase() == "failed") "FAILED" else "STOPPED"
                            val terminalError = recovered.error ?: if (terminalPhase == "FAILED") "Hermes run failed." else "Hermes run stopped."
                            val terminalTimestamp = System.currentTimeMillis()
                            localRunId?.let { ledgerId ->
                                chatDao.finishAgentRunWithoutResponse(
                                    localRunId = ledgerId,
                                    gatewayConfigId = gatewayConfigId,
                                    messageId = messageId,
                                    deliveryClaimUpdatedAt = deliveryClaim.get(),
                                    terminalPhase = terminalPhase,
                                    partialResponse = partialText,
                                    terminalError = terminalError,
                                    timestamp = terminalTimestamp
                                )
                            }
                            _uiState.update { state ->
                                state.copy(
                                    error = null,
                                    streamingState = if (terminalPhase == "STOPPED") {
                                        StreamingState.Stopped(partialText, upstreamStopConfirmed = true)
                                    } else {
                                        StreamingState.Error(terminalError, partialText)
                                    },
                                    streamingText = partialText,
                                    activeRunId = null,
                                    isLoading = false
                                )
                            }
                            activeDeliveryMessageId = null
                            activeDeliveryClaim = null
                            return@launch
                        }
                        else -> {
                            retryScheduler?.invoke(messageId, gatewayBaseUrl, gatewayConfigId)
                            _uiState.update { state ->
                                state.copy(
                                    error = null,
                                    streamingState = StreamingState.Error(
                                        "The run is still active on the VPS. Awwal will resume checking it when this chat reopens.",
                                        partialText
                                    ),
                                    streamingText = partialText,
                                    activeRunId = acknowledgedRunId,
                                    isLoading = false
                                )
                            }
                            activeDeliveryMessageId = null
                            activeDeliveryClaim = null
                            return@launch
                        }
                    }
                }
                // T6-F1: T1 answered the fresh POST with 204 gap/expired, so it already ran this
                // clientRequestId. Requeueing would loop on the same 204 and, once the tombstone
                // expires, run the prompt twice; mark it delivered and point to history instead.
                if (acknowledgedRunId == null && e.isStreamRequestAlreadyHandled()) {
                    val partialText = streamBuffer.toString().trim()
                    val failureMessage = connectionMessages.requestAlreadyHandled()
                    if (messageId != null && claimUpdatedAt != null) {
                        localRunId?.let { ledgerId ->
                            chatDao.finishAgentRunWithoutResponse(
                                localRunId = ledgerId,
                                gatewayConfigId = gatewayConfigId,
                                messageId = messageId,
                                deliveryClaimUpdatedAt = claimUpdatedAt,
                                terminalPhase = "FAILED",
                                partialResponse = partialText,
                                terminalError = failureMessage,
                                timestamp = System.currentTimeMillis()
                            )
                        }
                        retryWorkCanceller?.invoke(messageId)
                    }
                    if (streamingRunId == runId) {
                        _uiState.update { state ->
                            state.copy(
                                error = failureMessage,
                                streamingState = StreamingState.Error(failureMessage, partialText),
                                streamingText = partialText,
                                isLoading = false
                            )
                        }
                        activeDeliveryMessageId = null
                        activeDeliveryClaim = null
                    }
                    return@launch
                }
                // T6-F2: a 429/503 before acceptance starts the shared send cooldown; the
                // requeue below still runs, so the message stays queued, not lost.
                val httpFailure = if (acknowledgedRunId == null) GatewayHttpFailure.from(e) else null
                val cooldownWaitMillis = httpFailure?.let { sendCooldown.onChatFailure(it) }
                // T6-F1: same clientRequestId with a different prompt is never retried.
                val requestConflict = httpFailure is GatewayHttpFailure.Other &&
                    httpFailure.status == 422 &&
                    GatewayHttpFailure.errorCode(e) == GatewayHttpFailure.CLIENT_REQUEST_ID_CONFLICT
                val failureMessage = when {
                    requestConflict -> connectionMessages.clientRequestConflict()
                    cooldownWaitMillis == null -> "Network stream connection failed: ${e.message}"
                    httpFailure is GatewayHttpFailure.RateLimited ->
                        connectionMessages.sendRateLimited(cooldownWaitMillis)
                    else -> connectionMessages.sendUnavailable(cooldownWaitMillis)
                }
                if (requestConflict && messageId != null && claimUpdatedAt != null) {
                    val failureTimestamp = System.currentTimeMillis()
                    localRunId?.let { ledgerId ->
                        chatDao.markAgentRunTerminal(
                            localRunId = ledgerId,
                            phase = "FAILED",
                            partialResponse = streamBuffer.toString().trim(),
                            terminalError = failureMessage,
                            timestamp = failureTimestamp
                        )
                    }
                    chatDao.updateMessageDeliveryStatus(
                        messageId = messageId,
                        gatewayConfigId = gatewayConfigId,
                        status = "failed",
                        timestamp = failureTimestamp
                    )
                    retryWorkCanceller?.invoke(messageId)
                } else if (acknowledgedRunId == null && messageId != null && claimUpdatedAt != null) {
                    val failureTimestamp = System.currentTimeMillis()
                    val requeued = localRunId?.let { ledgerId ->
                        chatDao.failAgentRunAndRequeue(
                            localRunId = ledgerId,
                            gatewayConfigId = gatewayConfigId,
                            messageId = messageId,
                            deliveryClaimUpdatedAt = claimUpdatedAt,
                            partialResponse = streamBuffer.toString().trim(),
                            terminalError = e.message ?: "Stream failed before the VPS accepted the prompt.",
                            timestamp = failureTimestamp
                        )
                    } == true
                    if (requeued) {
                        retryScheduler?.invoke(
                            messageId,
                            gatewayBaseUrl,
                            gatewayConfigId
                        )
                        val agentName = _uiState.value.availableAgents
                            .firstOrNull { it.agentId == currentAgentId }
                            ?.name
                            ?: currentAgentId
                        deliveryNotifier?.invoke(agentName, prompt, true)
                    }
                }
                if (acknowledgedRunId == null && streamingRunId == runId) {
                    val partialText = streamBuffer.toString().trim()
                    _uiState.update { state ->
                        state.copy(
                            error = failureMessage,
                            streamingState = StreamingState.Error(e.message ?: "Stream failed", partialText),
                            streamingText = partialText,
                            isLoading = false
                        )
                    }
                }
                if (acknowledgedRunId == null && streamingRunId == runId) {
                    activeDeliveryMessageId = null
                    activeDeliveryClaim = null
                }
                if (acknowledgedRunId == null) return@launch
            } finally {
                stopDeliveryHeartbeat()
                streamConnection.clear(runId)
            }

            if (streamingRunId != runId) {
                return@launch
            }

            if (terminalRunPhase == "FAILED" || terminalRunPhase == "STOPPED") {
                val finalPartialText = streamBuffer.toString().trim()
                val terminalTimestamp = System.currentTimeMillis()
                val messageId = deliveryMessageId
                val claim = deliveryClaim.get().takeUnless { it == NO_DELIVERY_CLAIM }
                val ledgerId = localRunId
                if (messageId != null && claim != null && ledgerId != null) {
                    chatDao.finishAgentRunWithoutResponse(
                        localRunId = ledgerId,
                        gatewayConfigId = gatewayConfigId,
                        messageId = messageId,
                        deliveryClaimUpdatedAt = claim,
                        terminalPhase = terminalRunPhase!!,
                        partialResponse = finalPartialText,
                        terminalError = runSteps.lastOrNull()?.thought,
                        timestamp = terminalTimestamp
                    )
                    retryWorkCanceller?.invoke(messageId)
                }
                _uiState.update { state ->
                    state.copy(
                        error = null,
                        streamingText = finalPartialText,
                        streamingState = if (terminalRunPhase == "STOPPED") {
                            StreamingState.Stopped(finalPartialText, upstreamStopConfirmed = true)
                        } else {
                            StreamingState.Error(runSteps.lastOrNull()?.thought ?: "Hermes run failed.", finalPartialText)
                        },
                        activeRunId = null,
                        isLoading = false
                    )
                }
                activeDeliveryMessageId = null
                activeDeliveryClaim = null
                return@launch
            }

            // Flush finished stream text to the timeline cache
            // Mark this run terminal before the first suspending persistence call so a
            // simultaneous Stop/navigation event cannot persist the same response again.
            completingRunId = runId
            val finalStreamingText = streamBuffer.toString().trim()
            try {
                if (chatDao !== NoOpChatDao) {
                    val finalMessageTimestamp = System.currentTimeMillis()
                    val response = finalStreamingText.takeIf { it.isNotEmpty() }?.let {
                        ChatMessageEntity(
                            gatewayConfigId = gatewayConfigId,
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "AGENT",
                            textContent = finalStreamingText,
                            cardId = null,
                            cardSchema = null,
                            timestamp = finalMessageTimestamp,
                            remoteMessageId = remoteAssistantMessageId
                        )
                    }
                    val messageId = deliveryMessageId
                    if (messageId != null) {
                        val claimUpdatedAt = deliveryClaim.get()
                            .takeUnless { it == NO_DELIVERY_CLAIM }
                            ?: error("A persisted delivery must retain its claim timestamp.")
                        val completed = chatDao.completeMessageWithResponse(
                            gatewayConfigId = gatewayConfigId,
                            messageId = messageId,
                            deliveryClaimUpdatedAt = claimUpdatedAt,
                            response = response,
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            summary = finalStreamingText,
                            timestamp = finalMessageTimestamp,
                            localRunId = localRunId
                        )
                        if (completed) retryWorkCanceller?.invoke(messageId)
                        if (completed && response != null) {
                            reportAgentReply(gatewayConfigId, currentAgentId, currentSessionId, finalStreamingText, finalMessageTimestamp)
                        }
                    } else if (response != null) {
                        chatDao.insertMessage(response)
                        touchSession(
                            gatewayConfigId,
                            currentAgentId,
                            currentSessionId,
                            finalStreamingText,
                            finalMessageTimestamp
                        )
                        reportAgentReply(gatewayConfigId, currentAgentId, currentSessionId, finalStreamingText, finalMessageTimestamp)
                    }
                    _uiState.update { state ->
                        if (
                            streamingRunId != runId ||
                            activeConversationRevision != conversationRevision ||
                            state.activeAgentId != currentAgentId ||
                            state.activeSessionId != currentSessionId
                        ) return@update state
                        state.copy(
                            streamingText = "",
                            streamingState = StreamingState.Done(finalStreamingText),
                            activeRunId = null,
                            isLoading = false
                        )
                    }
                } else {
                    _uiState.update { state ->
                        if (
                            streamingRunId != runId ||
                            activeConversationRevision != conversationRevision ||
                            state.activeAgentId != currentAgentId ||
                            state.activeSessionId != currentSessionId
                        ) return@update state
                        val finalMessages = if (finalStreamingText.isNotEmpty()) {
                            state.messages + ChatMessage.AgentText(finalStreamingText)
                        } else {
                            state.messages
                        }
                        state.copy(
                            messages = finalMessages,
                            streamingText = "",
                            streamingState = StreamingState.Done(finalStreamingText),
                            activeRunId = null,
                            isLoading = false
                        )
                    }
                }
            } finally {
                if (completingRunId == runId) completingRunId = null
                if (streamingRunId == runId) {
                    activeDeliveryMessageId = null
                    activeDeliveryClaim = null
                }
            }
        }
        return true
    }

    private suspend fun pollAcceptedRun(runId: String, agentId: String): AgentRunStatusDto? {
        val startedAt = System.currentTimeMillis()
        var deadline = startedAt + RUN_RECOVERY_WINDOW_MILLIS
        val absoluteDeadline = startedAt + RUN_RECOVERY_ABSOLUTE_WINDOW_MILLIS
        var delayMillis = RUN_RECOVERY_INITIAL_POLL_MILLIS
        while (System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(delayMillis)
            // T6-F3: do not burn the recovery window while the phone is offline; time spent
            // waiting for a usable network extends the deadline (absolute cap 15 minutes).
            if (!connectivityObserver.status.value.isUsable) {
                val offlineSince = System.currentTimeMillis()
                val remaining = absoluteDeadline - offlineSince
                if (remaining <= 0L) return null
                kotlinx.coroutines.withTimeoutOrNull(remaining) { connectivityObserver.awaitUsable() }
                    ?: return null
                deadline = minOf(absoluteDeadline, deadline + (System.currentTimeMillis() - offlineSince))
            }
            val status = try {
                streamProcessor.getAgentRunStatus(runId, agentId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w("ChatViewModel", "Run status check failed: ${error.message}")
                null
            }
            if (status?.terminal == true || status?.status?.lowercase() in setOf(
                    "completed", "succeeded", "success", "failed", "cancelled", "canceled", "stopped"
                )
            ) {
                return status
            }
            if (deadline - System.currentTimeMillis() < RUN_RECOVERY_WINDOW_MILLIS - 30_000L) {
                delayMillis = RUN_RECOVERY_BACKOFF_POLL_MILLIS
            }
        }
        return null
    }

    /**
     * Reconnecting resumes the run on screen in place. Runs of other conversations finish through the
     * retry worker: resuming them here would replace the conversation the user is reading.
     */
    private suspend fun recoverRunsAfterReconnect(gatewayConfigId: String) {
        val runs = chatDao.getRecoverableAgentRuns(gatewayConfigId)
        if (gatewayConfigId != installedGatewayConfigId || gatewayTransitionInProgress) return
        val state = _uiState.value
        val (visible, others) = runs.partition {
            it.agentId == state.activeAgentId && it.sessionId == state.activeSessionId
        }
        visible.lastOrNull()?.let { resumePersistedAgentRun(gatewayConfigId, targetLocalRunId = it.localRunId) }
        // A run that waits for approval needs the user, not a poll.
        others.filter { it.phase != "WAITING_APPROVAL" }.forEach { run ->
            retryScheduler?.invoke(run.messageId, installedGatewayBaseUrl, gatewayConfigId)
        }
    }

    private fun resumePersistedAgentRun(
        gatewayConfigId: String,
        targetLocalRunId: String? = null
    ) {
        if (streamingJob?.isActive == true || cancellationJob?.isActive == true) return
        streamingJob = viewModelScope.launch {
            val recoverableRuns = chatDao.getRecoverableAgentRuns(gatewayConfigId)
            val persistedRun = if (targetLocalRunId == null) {
                recoverableRuns.lastOrNull()
            } else {
                recoverableRuns.firstOrNull { it.localRunId == targetLocalRunId }
            } ?: return@launch
            val upstreamRunId = persistedRun.runId ?: return@launch
            val requestMessage = chatDao.getMessageById(persistedRun.messageId, gatewayConfigId) ?: return@launch
            val runEpoch = ++streamingRunId
            activeConversationRevision++
            _uiState.update {
                it.copy(
                    activeAgentId = persistedRun.agentId,
                    activeSessionId = persistedRun.sessionId,
                    messages = emptyList(),
                    runActivity = null,
                    activeGenerativeUi = null,
                    pendingActionApproval = null,
                    activeAgentRuntimeCapabilities = it.availableAgents.runtimeCapabilitiesFor(persistedRun.agentId)
                )
            }
            observeSessions(persistedRun.agentId)
            observeMessagesAndThoughts(persistedRun.agentId, persistedRun.sessionId)
            refreshAgentCommands(persistedRun.agentId)
            activeDeliveryMessageId = persistedRun.messageId
            activeDeliveryClaim = java.util.concurrent.atomic.AtomicLong(requestMessage.deliveryUpdatedAt)
            if (persistedRun.phase == "WAITING_APPROVAL") {
                val persistedSteps = runCatching {
                    Json.decodeFromString<List<ThoughtFramePayload>>(persistedRun.activityStepsJson)
                }.getOrDefault(emptyList())
                val restoredApproval = persistedSteps.restoredPendingApproval()
                if (restoredApproval != null) {
                    _uiState.update { state ->
                        state.copy(
                            streamingText = persistedRun.partialResponse,
                            streamingState = StreamingState.Streaming(
                                text = persistedRun.partialResponse,
                                cursorVisible = false
                            ),
                            activeRunId = upstreamRunId,
                            pendingActionApproval = restoredApproval,
                            isLoading = false,
                            error = null
                        )
                    }
                    activeDeliveryMessageId = null
                    activeDeliveryClaim = null
                    return@launch
                }

                val recoveryError = "Approval details expired after restart. Try the run again."
                val timestamp = System.currentTimeMillis()
                chatDao.finishAgentRunWithoutResponse(
                    localRunId = persistedRun.localRunId,
                    gatewayConfigId = gatewayConfigId,
                    messageId = persistedRun.messageId,
                    deliveryClaimUpdatedAt = requestMessage.deliveryUpdatedAt,
                    terminalPhase = "FAILED",
                    partialResponse = persistedRun.partialResponse,
                    terminalError = recoveryError,
                    timestamp = timestamp
                )
                _uiState.update { state ->
                    state.copy(
                        streamingText = persistedRun.partialResponse,
                        streamingState = StreamingState.Error(recoveryError, persistedRun.partialResponse),
                        activeRunId = null,
                        isLoading = false,
                        error = null
                    )
                }
                activeDeliveryMessageId = null
                activeDeliveryClaim = null
                return@launch
            }
            _uiState.update { state ->
                state.copy(
                    streamingText = persistedRun.partialResponse,
                    streamingState = StreamingState.Streaming(persistedRun.partialResponse),
                    activeRunId = upstreamRunId,
                    isLoading = true,
                    error = null
                )
            }
            chatDao.updateAgentRunProgress(
                localRunId = persistedRun.localRunId,
                runId = upstreamRunId,
                phase = "RECONNECTING",
                currentActivity = "Reconnecting to Hermes run",
                activityStepsJson = persistedRun.activityStepsJson,
                partialResponse = persistedRun.partialResponse,
                terminalError = null,
                updatedAt = System.currentTimeMillis()
            )
            val recovered = pollAcceptedRun(upstreamRunId, persistedRun.agentId)
            if (streamingRunId != runEpoch) return@launch
            val status = recovered?.status?.lowercase()
            if (status in setOf("completed", "succeeded", "success")) {
                val finalText = recovered?.output?.takeIf { it.isNotBlank() } ?: persistedRun.partialResponse
                val timestamp = System.currentTimeMillis()
                val response = finalText.takeIf { it.isNotBlank() }?.let {
                    ChatMessageEntity(
                        gatewayConfigId = gatewayConfigId,
                        agentId = persistedRun.agentId,
                        sessionId = persistedRun.sessionId,
                        senderType = "AGENT",
                        textContent = it,
                        cardId = null,
                        cardSchema = null,
                        timestamp = timestamp
                    )
                }
                val recoveredCompleted = chatDao.completeMessageWithResponse(
                    gatewayConfigId = gatewayConfigId,
                    messageId = persistedRun.messageId,
                    deliveryClaimUpdatedAt = requestMessage.deliveryUpdatedAt,
                    response = response,
                    agentId = persistedRun.agentId,
                    sessionId = persistedRun.sessionId,
                    summary = finalText,
                    timestamp = timestamp,
                    localRunId = persistedRun.localRunId
                )
                retryWorkCanceller?.invoke(persistedRun.messageId)
                if (recoveredCompleted && response != null) {
                    reportAgentReply(gatewayConfigId, persistedRun.agentId, persistedRun.sessionId, finalText, timestamp)
                }
                _uiState.update {
                    it.copy(
                        streamingText = "",
                        streamingState = StreamingState.Done(finalText),
                        activeRunId = null,
                        isLoading = false
                    )
                }
            } else if (status in setOf("failed", "cancelled", "canceled", "stopped")) {
                val phase = if (status == "failed") "FAILED" else "STOPPED"
                val error = recovered?.error ?: if (phase == "FAILED") "Hermes run failed." else "Hermes run stopped."
                val timestamp = System.currentTimeMillis()
                chatDao.finishAgentRunWithoutResponse(
                    localRunId = persistedRun.localRunId,
                    gatewayConfigId = gatewayConfigId,
                    messageId = persistedRun.messageId,
                    deliveryClaimUpdatedAt = requestMessage.deliveryUpdatedAt,
                    terminalPhase = phase,
                    partialResponse = persistedRun.partialResponse,
                    terminalError = error,
                    timestamp = timestamp
                )
                _uiState.update {
                    it.copy(
                        streamingText = persistedRun.partialResponse,
                        streamingState = if (phase == "STOPPED") {
                            StreamingState.Stopped(persistedRun.partialResponse, true)
                        } else {
                            StreamingState.Error(error, persistedRun.partialResponse)
                        },
                        activeRunId = null,
                        isLoading = false,
                        error = null
                    )
                }
            } else {
                retryScheduler?.invoke(persistedRun.messageId, installedGatewayBaseUrl, gatewayConfigId)
                _uiState.update {
                    it.copy(
                        streamingText = persistedRun.partialResponse,
                        streamingState = StreamingState.Error(
                            "The VPS run is still active. Reopen this chat to check it again.",
                            persistedRun.partialResponse
                        ),
                        activeRunId = upstreamRunId,
                        isLoading = false,
                        error = null
                    )
                }
            }
            activeDeliveryMessageId = null
            activeDeliveryClaim = null
        }
    }

    private fun cancelStreaming(
        requestUpstreamStop: Boolean = true
    ): kotlinx.coroutines.Job? {
        cancellationJob?.takeIf { it.isActive }?.let { return it }
        if (completingRunId != null) return null
        val state = _uiState.value
        if (!state.streamingState.isActive() && streamingJob?.isActive != true) return null
        val conversationRevision = activeConversationRevision
        val cancellationTimestamp = System.currentTimeMillis()
        val partialText = state.streamingState.visibleText().ifBlank { state.streamingText }.trim()
        val agentId = state.activeAgentId
        val sessionId = state.activeSessionId
        val gatewayConfigId = installedGatewayConfigId
        val gatewayBaseUrl = installedGatewayBaseUrl
        val deliveryMessageId = activeDeliveryMessageId
        val deliveryClaim = activeDeliveryClaim
        val runId = state.activeRunId
        val streamingJobToCancel = streamingJob
        streamConnection.reset()
        streamingJobToCancel?.cancel()
        streamingJob = null
        val cancellationRunId = ++streamingRunId
        activeDeliveryMessageId = null
        activeDeliveryClaim = null
        val job = viewModelScope.launch {
            streamingJobToCancel?.join()
            val stopRequestAccepted =
                if (
                    requestUpstreamStop &&
                    !runId.isNullOrBlank() &&
                    state.activeAgentRuntimeCapabilities.runStop
                ) {
                    runCatching {
                        streamProcessor.sendUiAction(agentId, sessionId, "run.stop", mapOf("runId" to runId))
                    }.onFailure { error ->
                        Log.w("ChatViewModel", "Unable to stop upstream run $runId: ${error.message}")
                    }.isSuccess
                } else {
                    false
                }
            val observedRunStatus = if (stopRequestAccepted && !runId.isNullOrBlank()) {
                pollAcceptedRun(runId, agentId)
            } else {
                null
            }
            val observedStatus = observedRunStatus?.status?.lowercase()
            val terminalPhase = when {
                runId.isNullOrBlank() -> "STOPPED"
                observedStatus in setOf("completed", "succeeded", "success") -> "COMPLETED"
                observedStatus == "failed" -> "FAILED"
                observedStatus in setOf("cancelled", "canceled", "stopped") -> "STOPPED"
                else -> null
            }
            val finalText = if (terminalPhase == "COMPLETED") {
                observedRunStatus?.output?.takeIf { it.isNotBlank() } ?: partialText
            } else {
                partialText
            }
            val terminalError = observedRunStatus?.error
            val canFinalizeLocally = terminalPhase != null
            if (chatDao !== NoOpChatDao) {
                val response = finalText.takeIf { it.isNotEmpty() }?.let {
                    ChatMessageEntity(
                        gatewayConfigId = gatewayConfigId,
                        agentId = agentId,
                        sessionId = sessionId,
                        senderType = "AGENT",
                        textContent = finalText,
                        cardId = null,
                        cardSchema = null,
                        timestamp = cancellationTimestamp
                    )
                }
                val deliveryClaimUpdatedAt = deliveryClaim?.get()
                    ?.takeUnless { it == NO_DELIVERY_CLAIM }
                if (deliveryMessageId != null && deliveryClaimUpdatedAt != null) {
                    val ledgerRun = chatDao.getAgentRunForMessage(deliveryMessageId, gatewayConfigId)
                    val ledgerRunId = ledgerRun?.localRunId
                    if (terminalPhase in setOf("COMPLETED", "STOPPED")) {
                        val completed = chatDao.completeMessageWithResponse(
                            gatewayConfigId = gatewayConfigId,
                            messageId = deliveryMessageId,
                            deliveryClaimUpdatedAt = deliveryClaimUpdatedAt,
                            response = response,
                            agentId = agentId,
                            sessionId = sessionId,
                            summary = finalText,
                            timestamp = cancellationTimestamp,
                            localRunId = ledgerRunId,
                            terminalPhase = terminalPhase!!
                        )
                        if (completed) retryWorkCanceller?.invoke(deliveryMessageId)
                        if (completed && response != null && terminalPhase == "COMPLETED") {
                            reportAgentReply(gatewayConfigId, agentId, sessionId, finalText, cancellationTimestamp)
                        }
                    } else if (terminalPhase == "FAILED" && ledgerRunId != null) {
                        val completed = chatDao.finishAgentRunWithoutResponse(
                            localRunId = ledgerRunId,
                            gatewayConfigId = gatewayConfigId,
                            messageId = deliveryMessageId,
                            deliveryClaimUpdatedAt = deliveryClaimUpdatedAt,
                            terminalPhase = "FAILED",
                            partialResponse = partialText,
                            terminalError = terminalError ?: "Hermes run failed.",
                            timestamp = cancellationTimestamp
                        )
                        if (completed) retryWorkCanceller?.invoke(deliveryMessageId)
                    } else if (ledgerRunId != null && !runId.isNullOrBlank()) {
                        chatDao.updateAgentRunProgress(
                            localRunId = ledgerRunId,
                            runId = runId,
                            phase = "RECONNECTING",
                            currentActivity = if (requestUpstreamStop) {
                                "Checking unconfirmed stop request"
                            } else {
                                "Run continues on the VPS"
                            },
                            activityStepsJson = ledgerRun.activityStepsJson.ifBlank { "[]" },
                            partialResponse = partialText,
                            terminalError = null,
                            updatedAt = cancellationTimestamp
                        )
                        retryScheduler?.invoke(deliveryMessageId, gatewayBaseUrl, gatewayConfigId)
                    }
                } else if (response != null && terminalPhase in setOf("COMPLETED", "STOPPED")) {
                    chatDao.insertMessage(response)
                    touchSession(gatewayConfigId, agentId, sessionId, finalText, cancellationTimestamp)
                }
            }
            val stoppedState = when (terminalPhase) {
                "COMPLETED" -> StreamingState.Done(finalText)
                "FAILED" -> StreamingState.Error(terminalError ?: "Hermes run failed.", partialText)
                "STOPPED" -> StreamingState.Stopped(
                    text = partialText,
                    upstreamStopConfirmed = true
                )
                else -> StreamingState.Error(
                    message = if (requestUpstreamStop) {
                        "Stop was requested but is not terminal yet. Awwal will keep checking the existing VPS run."
                    } else {
                        "This run is continuing on the VPS. Awwal will reconnect without resubmitting it."
                    },
                    text = partialText
                )
            }
            if (chatDao === NoOpChatDao) {
                _uiState.update { current ->
                    if (
                        activeConversationRevision != conversationRevision ||
                        streamingRunId != cancellationRunId ||
                        current.activeAgentId != agentId ||
                        current.activeSessionId != sessionId
                    ) return@update current
                    current.copy(
                        messages = if (canFinalizeLocally && finalText.isNotEmpty()) current.messages + ChatMessage.AgentText(finalText) else current.messages,
                        streamingText = if (canFinalizeLocally) "" else partialText,
                        streamingState = stoppedState,
                        activeRunId = if (canFinalizeLocally) null else runId,
                        isLoading = false
                    )
                }
            } else {
                _uiState.update { current ->
                    if (
                        activeConversationRevision != conversationRevision ||
                        streamingRunId != cancellationRunId ||
                        current.activeAgentId != agentId ||
                        current.activeSessionId != sessionId
                    ) return@update current
                    current.copy(
                        streamingText = if (canFinalizeLocally) "" else partialText,
                        streamingState = stoppedState,
                        activeRunId = if (canFinalizeLocally) null else runId,
                        isLoading = false
                    )
                }
            }
        }
        cancellationJob = job
        job.invokeOnCompletion {
            if (cancellationJob === job) cancellationJob = null
        }
        return job
    }

    private fun requestActionApproval(action: String, payload: Map<String, String>) {
        if (action.isBlank()) {
            _uiState.update { it.copy(error = "Action is missing an id.") }
            return
        }
        _uiState.update { state ->
            state.copy(
                pendingActionApproval = PendingActionApproval(
                    action = action,
                    payload = payload,
                    agentId = state.activeAgentId,
                    sessionId = state.activeSessionId,
                    requestedAt = System.currentTimeMillis()
                ),
                error = null
            )
        }
    }

    private fun approvePendingAction() {
        val pending = _uiState.value.pendingActionApproval ?: return
        val needsRunRecovery = pending.action == "approval.respond" && streamingJob?.isActive != true
        val approvalGatewayRevision = gatewayConfigRevision
        val approvalConversationRevision = activeConversationRevision
        _uiState.update { it.copy(pendingActionApproval = null) }
        dispatchAction(
            action = pending.action,
            payload = pending.payload,
            targetAgentId = pending.agentId,
            targetSessionId = pending.sessionId,
            onSuccess = {
                if (pending.action == "approval.respond") {
                    completeApprovalSubmission(pending, needsRunRecovery)
                }
            },
            onFailure = {
                restorePendingApprovalIfCurrent(
                    pending,
                    approvalGatewayRevision,
                    approvalConversationRevision
                )
            }
        )
    }

    private fun rejectPendingAction() {
        val pending = _uiState.value.pendingActionApproval ?: return
        val gatewayConfigId = installedGatewayConfigId
        val approvalGatewayRevision = gatewayConfigRevision
        val approvalConversationRevision = activeConversationRevision
        _uiState.update { it.copy(pendingActionApproval = null, error = null) }
        if (pending.action == "approval.respond") {
            val needsRunRecovery = streamingJob?.isActive != true
            dispatchAction(
                action = pending.action,
                payload = pending.rejectPayload,
                targetAgentId = pending.agentId,
                targetSessionId = pending.sessionId,
                onSuccess = { completeApprovalSubmission(pending, needsRunRecovery) },
                onFailure = {
                    restorePendingApprovalIfCurrent(
                        pending,
                        approvalGatewayRevision,
                        approvalConversationRevision
                    )
                }
            )
            return
        }
        viewModelScope.launch {
            val text = "Rejected action: ${pending.action}"
            if (chatDao !== NoOpChatDao) {
                val timestamp = System.currentTimeMillis()
                chatDao.insertMessage(
                    ChatMessageEntity(
                        gatewayConfigId = gatewayConfigId,
                        agentId = pending.agentId,
                        sessionId = pending.sessionId,
                        senderType = "COMMAND",
                        textContent = text,
                        cardId = null,
                        cardSchema = null,
                        timestamp = timestamp
                    )
                )
                touchSession(gatewayConfigId, pending.agentId, pending.sessionId, text, timestamp)
            } else {
                _uiState.update { state -> state.copy(messages = state.messages + ChatMessage.Command(text)) }
            }
        }
    }

    private fun restorePendingApprovalIfCurrent(
        pending: PendingActionApproval,
        expectedGatewayRevision: Long,
        expectedConversationRevision: Long
    ) {
        _uiState.update { state ->
            if (
                gatewayConfigRevision == expectedGatewayRevision &&
                activeConversationRevision == expectedConversationRevision &&
                state.activeAgentId == pending.agentId &&
                state.activeSessionId == pending.sessionId
            ) {
                state.copy(pendingActionApproval = pending)
            } else {
                state
            }
        }
    }

    private fun completeApprovalSubmission(
        pending: PendingActionApproval,
        needsRunRecovery: Boolean
    ) {
        val gatewayConfigId = installedGatewayConfigId
        val upstreamRunId = pending.payload["runId"] ?: return
        viewModelScope.launch {
            val run = chatDao.getRecoverableAgentRuns(gatewayConfigId).firstOrNull {
                it.runId == upstreamRunId &&
                    it.agentId == pending.agentId &&
                    it.sessionId == pending.sessionId
            } ?: return@launch
            val timestamp = System.currentTimeMillis()
            chatDao.updateAgentRunPhase(
                localRunId = run.localRunId,
                phase = if (needsRunRecovery) "RECONNECTING" else "RUNNING",
                currentActivity = if (needsRunRecovery) {
                    "Approval sent — checking the same run"
                } else {
                    "Approval sent — Hermes is continuing"
                },
                updatedAt = timestamp
            )
            if (needsRunRecovery) {
                retryScheduler?.invoke(run.messageId, installedGatewayBaseUrl, gatewayConfigId)
            }
            _uiState.update { state ->
                if (state.activeAgentId != run.agentId || state.activeSessionId != run.sessionId) state
                else if (needsRunRecovery) state.copy(
                    streamingText = run.partialResponse,
                    streamingState = StreamingState.Error(
                        "Approval sent. Awwal will continue checking the same VPS run.",
                        run.partialResponse
                    ),
                    activeRunId = upstreamRunId,
                    isLoading = false,
                    error = null
                ) else state.copy(pendingActionApproval = null, error = null)
            }
        }
    }

    private fun dispatchAction(
        action: String,
        payload: Map<String, String>,
        targetAgentId: String? = null,
        targetSessionId: String? = null,
        onSuccess: (() -> Unit)? = null,
        onFailure: ((String) -> Unit)? = null
    ) {
        val launchState = _uiState.value
        val currentAgentId = targetAgentId ?: launchState.activeAgentId
        val currentSessionId = targetSessionId ?: launchState.activeSessionId
        val isApprovalResponse = action == "approval.respond"
        val conversationRevision = activeConversationRevision
        val gatewayRevision = gatewayConfigRevision
        val gatewayConfigId = installedGatewayConfigId
        launchConnectionScoped {
            _uiState.update {
                if (
                    activeConversationRevision == conversationRevision &&
                    gatewayConfigRevision == gatewayRevision &&
                    it.activeAgentId == currentAgentId &&
                    it.activeSessionId == currentSessionId
                ) it.copy(isLoading = true) else it
            }
            try {
                val result = streamProcessor.sendUiAction(currentAgentId, currentSessionId, action, payload)
                if (gatewayRevision != gatewayConfigRevision) return@launchConnectionScoped
                val resultText = result.text.ifBlank { "Action '$action' completed." }
                val updatedUi = result.updatedUi
                val updatedUiSchema = updatedUi?.get("schema") as? JsonObject ?: updatedUi
                val updatedUiCardId = updatedUi
                    ?.get("cardId")
                    ?.toString()
                    ?.trim('"')
                    ?.takeIf { it.isNotBlank() }
                    ?: updatedUiSchema
                        ?.get("id")
                        ?.toString()
                        ?.trim('"')
                        ?.takeIf { it.isNotBlank() }
                    ?: "action_${action}_${System.currentTimeMillis()}"

                if (chatDao !== NoOpChatDao) {
                    val actionTimestamp = System.currentTimeMillis()
                    if (result.text.isNotBlank() && !isApprovalResponse) {
                        chatDao.insertMessage(
                            ChatMessageEntity(
                                gatewayConfigId = gatewayConfigId,
                                agentId = currentAgentId,
                                sessionId = currentSessionId,
                                senderType = "AGENT",
                                textContent = result.text,
                                cardId = null,
                                cardSchema = null,
                                timestamp = actionTimestamp
                            )
                        )
                    }
                    if (updatedUiSchema != null) {
                        chatDao.insertMessage(
                            ChatMessageEntity(
                                gatewayConfigId = gatewayConfigId,
                                agentId = currentAgentId,
                                sessionId = currentSessionId,
                                senderType = "UI",
                                textContent = null,
                                cardId = updatedUiCardId,
                                cardSchema = updatedUiSchema.toString(),
                                timestamp = actionTimestamp + 1
                            )
                        )
                    }
                    if (!isApprovalResponse) {
                        touchSession(gatewayConfigId, currentAgentId, currentSessionId, resultText, actionTimestamp)
                    }
                    _uiState.update { state ->
                        if (
                            activeConversationRevision != conversationRevision ||
                            gatewayConfigRevision != gatewayRevision ||
                            state.activeAgentId != currentAgentId ||
                            state.activeSessionId != currentSessionId
                        ) return@update state
                        state.copy(
                            isLoading = false,
                            activeGenerativeUi = updatedUiSchema ?: state.activeGenerativeUi
                        )
                    }
                } else {
                    _uiState.update { state ->
                        if (
                            activeConversationRevision != conversationRevision ||
                            gatewayConfigRevision != gatewayRevision ||
                            state.activeAgentId != currentAgentId ||
                            state.activeSessionId != currentSessionId
                        ) return@update state
                        val actionMessages = buildList {
                            if (result.text.isNotBlank() && !isApprovalResponse) {
                                add(ChatMessage.AgentText(result.text))
                            }
                            if (updatedUiSchema != null) add(ChatMessage.GenerativeUiCard(updatedUiCardId, updatedUiSchema))
                        }
                        state.copy(
                            isLoading = false,
                            activeGenerativeUi = updatedUiSchema ?: state.activeGenerativeUi,
                            messages = state.messages + actionMessages
                        )
                    }
                }
                onSuccess?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (gatewayRevision != gatewayConfigRevision) return@launchConnectionScoped
                onFailure?.invoke(e.message ?: "Action request failed")
                val fallbackText = "Connected agent action '$action' failed."
                if (isApprovalResponse) {
                    _uiState.update { state ->
                        if (
                            activeConversationRevision != conversationRevision ||
                            gatewayConfigRevision != gatewayRevision ||
                            state.activeAgentId != currentAgentId ||
                            state.activeSessionId != currentSessionId
                        ) return@update state
                        state.copy(
                            isLoading = false,
                            error = "Approval response failed: ${e.message}"
                        )
                    }
                } else if (chatDao !== NoOpChatDao) {
                    val fallbackTimestamp = System.currentTimeMillis()
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            gatewayConfigId = gatewayConfigId,
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "AGENT",
                            textContent = fallbackText,
                            cardId = null,
                            cardSchema = null,
                            timestamp = fallbackTimestamp
                        )
                    )
                    touchSession(gatewayConfigId, currentAgentId, currentSessionId, fallbackText, fallbackTimestamp)
                    _uiState.update { state ->
                        if (
                            activeConversationRevision != conversationRevision ||
                            gatewayConfigRevision != gatewayRevision ||
                            state.activeAgentId != currentAgentId ||
                            state.activeSessionId != currentSessionId
                        ) return@update state
                        state.copy(
                            isLoading = false,
                            error = "Connected agent action failed."
                        )
                    }
                } else {
                    _uiState.update { state ->
                        if (
                            activeConversationRevision != conversationRevision ||
                            gatewayConfigRevision != gatewayRevision ||
                            state.activeAgentId != currentAgentId ||
                            state.activeSessionId != currentSessionId
                        ) return@update state
                        state.copy(
                            isLoading = false,
                            error = "Connected agent action failed.",
                            messages = state.messages + ChatMessage.AgentText(fallbackText)
                        )
                    }
                }
            }
        }
    }

    /**
     * Runs [block] unless the gateway is changing. [onNotRun] is called (from the completion handler) when the
     * block never started: skipped because the gateway was changing, or cancelled before it was dispatched.
     */
    private fun launchConnectionScoped(
        onNotRun: (() -> Unit)? = null,
        block: suspend () -> Unit
    ): kotlinx.coroutines.Job {
        val started = java.util.concurrent.atomic.AtomicBoolean(false)
        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            if (!gatewayConfigurationReady || gatewayTransitionInProgress) return@launch
            started.set(true)
            block()
        }
        connectionScopedJobs += job
        job.invokeOnCompletion {
            connectionScopedJobs -= job
            if (!started.get()) onNotRun?.invoke()
        }
        job.start()
        return job
    }

    private suspend fun cancelConnectionScopedJobs() {
        val jobs = synchronized(connectionScopedJobs) { connectionScopedJobs.toList() }
        jobs.forEach { it.cancel() }
        jobs.forEach { it.join() }
    }

    private suspend fun cancelPendingRetryWork(messageIds: List<Int>) {
        messageIds.distinct().forEach { messageId ->
            retryWorkCanceller?.invoke(messageId)
        }
    }

    private fun invalidateSetupRedemption() {
        setupAttemptGeneration++
        setupRedemptionJob?.cancel()
        setupRedemptionJob = null
        _uiState.update { it.copy(isLoading = false) }
    }

    private suspend fun cancelOtherSetupRedemption() {
        val currentJob = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]
        val setupJob = setupRedemptionJob
        if (setupJob != null && setupJob !== currentJob) {
            setupAttemptGeneration++
            setupJob.cancel()
            setupJob.join()
            if (setupRedemptionJob === setupJob) setupRedemptionJob = null
        }
    }

    private fun setSessionPinned(agentId: String, sessionId: String, pinned: Boolean) {
        if (!requireStableGateway()) return
        val dao = chatDao
        val gatewayConfigId = installedGatewayConfigId
        val revision = gatewayConfigRevision
        launchConnectionScoped {
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            dao.setSessionPinned(gatewayConfigId, agentId, sessionId, pinned)
            _uiState.update {
                if (revision != gatewayConfigRevision) return@update it
                it.copy(error = null)
            }
        }
    }

    private fun setSessionArchived(agentId: String, sessionId: String, archived: Boolean) {
        if (!requireStableGateway()) return
        val dao = chatDao
        val gatewayConfigId = installedGatewayConfigId
        val revision = gatewayConfigRevision
        launchConnectionScoped {
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            dao.setSessionArchived(gatewayConfigId, agentId, sessionId, archived)
            if (revision != gatewayConfigRevision || gatewayTransitionInProgress) {
                return@launchConnectionScoped
            }
            if (archived &&
                _uiState.value.activeAgentId == agentId &&
                _uiState.value.activeSessionId == sessionId
            ) {
                val fallbackSession = dao.getSessionsForAgent(gatewayConfigId, agentId).first()
                    .firstOrNull { !it.archived && it.sessionId != sessionId }
                if (
                    fallbackSession != null &&
                    revision == gatewayConfigRevision &&
                    !gatewayTransitionInProgress
                ) {
                    switchAgent(agentId, fallbackSession.sessionId)
                }
            }
            _uiState.update {
                if (revision != gatewayConfigRevision) return@update it
                it.copy(error = null)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // T3-F2: edit the last user message / regenerate the last response
    // ---------------------------------------------------------------------------------------------

    private fun beginEditMessage(messageId: Int) {
        val state = _uiState.value
        val target = state.lastTurnEdit?.takeIf { it.userMessageId == messageId }
        val message = state.messages.lastOrNull { it is ChatMessage.User && it.messageId == messageId } as? ChatMessage.User
        if (target == null || message == null) {
            _uiState.update { it.copy(error = editMessages.onlyLastMessageEditable()) }
            return
        }
        val draftKey = conversationDraftKey(state.activeAgentId, state.activeSessionId)
        val previousDraft = state.editingMessage?.previousDraft ?: state.composerDrafts[draftKey].orEmpty()
        _uiState.update {
            it.copy(
                editingMessage = MessageEditSession(
                    messageId = messageId,
                    originalText = message.text,
                    mode = target.mode,
                    previousDraft = previousDraft
                ),
                error = null
            )
        }
        updateComposerDraft(state.activeAgentId, state.activeSessionId, message.text)
    }

    private fun cancelEditMessage() {
        val state = _uiState.value
        val editing = state.editingMessage ?: return
        _uiState.update { it.copy(editingMessage = null) }
        updateComposerDraft(state.activeAgentId, state.activeSessionId, editing.previousDraft)
    }

    private fun submitEditedMessage(text: String) {
        val state = _uiState.value
        val editing = state.editingMessage
        if (editing == null) {
            // The edit ended while the confirmation was open (conversation or gateway changed): the composer
            // already cleared itself on send, so give the text back instead of dropping it.
            if (text.isNotBlank()) updateComposerDraft(state.activeAgentId, state.activeSessionId, text)
            return
        }
        if (editing.isSubmitting || text.isBlank()) return
        when (editing.mode) {
            MessageEditMode.CopyToComposer -> {
                _uiState.update { it.copy(editingMessage = null) }
                sendMessage(text, emptyList())
            }
            MessageEditMode.LocalUndelivered -> submitUndeliveredEdit(editing, text)
            MessageEditMode.Rewind -> rewindAndSend(editing.messageId, text, regenerate = false)
        }
    }

    /**
     * T3-F2: an edit submit that stops before anything changed. The composer cleared itself before
     * [ChatIntent.SubmitEditedMessage] arrived, so the edited text goes back into it; the banner stays.
     */
    private fun refuseEditSubmit(agentId: String, sessionId: String, text: String?, error: String) {
        _uiState.update { it.copy(error = error) }
        text?.let { updateComposerDraft(agentId, sessionId, it) }
    }

    private fun submitUndeliveredEdit(editing: MessageEditSession, text: String) {
        val agentId = _uiState.value.activeAgentId
        val sessionId = _uiState.value.activeSessionId
        if (!requireStableGateway()) {
            updateComposerDraft(agentId, sessionId, text)
            return
        }
        val gatewayConfigId = installedGatewayConfigId
        val revision = gatewayConfigRevision
        launchConnectionScoped(
            onNotRun = {
                if (installedGatewayConfigId == gatewayConfigId) {
                    refuseEditSubmit(agentId, sessionId, text, CONNECTION_UPDATING_MESSAGE)
                }
            }
        ) {
            val entity = chatDao.getMessageById(editing.messageId, gatewayConfigId)
            if (revision != gatewayConfigRevision) return@launchConnectionScoped
            // Retries reuse the persisted clientRequestId and the gateway binds an id to its payload, so a
            // changed text gets a fresh id (same format as startAgentTask); unchanged text keeps the old one.
            val newClientRequestId = if (entity != null && entity.textContent == text) {
                entity.clientRequestId
            } else {
                "${agentId}_${sessionId}_${java.util.UUID.randomUUID()}"
            }
            val updated = if (entity == null) {
                0
            } else {
                chatDao.updateUndeliveredMessageText(
                    messageId = editing.messageId,
                    gatewayConfigId = gatewayConfigId,
                    text = text,
                    newClientRequestId = newClientRequestId,
                    now = System.currentTimeMillis()
                )
            }
            _uiState.update { it.copy(editingMessage = null) }
            if (updated == 1) {
                retryMessage(editing.messageId)
            } else {
                updateComposerDraft(agentId, sessionId, text)
                _uiState.update { it.copy(error = editMessages.undeliveredMessageChanged()) }
            }
        }
    }

    private fun regenerateResponse(userMessageId: Int, agentMessageId: Int?) {
        // Checked before the turn match: a cooldown hides Regenerate (computeLastTurnEdit), and a confirmation
        // that was already open must explain the wait instead of claiming the conversation changed.
        val cooldownRemaining = activeSendCooldownMillis()
        if (cooldownRemaining > 0L) {
            _uiState.update { it.copy(error = connectionMessages.sendCooldownGate(cooldownRemaining)) }
            return
        }
        val target = _uiState.value.lastTurnEdit
        if (target == null || target.mode != MessageEditMode.Rewind) {
            _uiState.update { it.copy(error = editMessages.onlyLatestReplyRegenerable()) }
            return
        }
        if (target.userMessageId != userMessageId || target.agentMessageId != agentMessageId) {
            // The latest turn changed while the confirmation was open (sync from another device, a new run):
            // never rewind a turn the user did not confirm.
            _uiState.update { it.copy(error = editMessages.regenerateTurnChanged()) }
            return
        }
        rewindAndSend(userMessageId, text = null, regenerate = true)
    }

    private fun rewindAndSend(userMessageId: Int, text: String?, regenerate: Boolean) {
        val state = _uiState.value
        val agentId = state.activeAgentId
        val sessionId = state.activeSessionId
        if (!requireStableGateway()) {
            text?.let { updateComposerDraft(agentId, sessionId, it) }
            return
        }
        newRunBlockReason()?.let { reason ->
            refuseEditSubmit(agentId, sessionId, text, reason)
            return
        }
        // T6-F2: the rewind is always followed by a send, which startAgentTask would refuse during a cooldown.
        // Refuse before Hermes deletes anything, so the user never loses the exchange to a wait.
        val cooldownRemaining = activeSendCooldownMillis()
        if (cooldownRemaining > 0L) {
            refuseEditSubmit(agentId, sessionId, text, connectionMessages.sendCooldownGate(cooldownRemaining))
            return
        }
        if (
            rewindJob?.isActive == true ||
            streamingJob?.isActive == true ||
            cancellationJob?.isActive == true ||
            nativeSessionPreparationJob?.isActive == true
        ) {
            refuseEditSubmit(
                agentId,
                sessionId,
                text,
                editMessages.finishRunBeforeEditing()
            )
            return
        }
        if (!state.availableAgents.runtimeCapabilitiesFor(agentId).rewind) {
            _uiState.update { current ->
                current.copy(
                    editingMessage = current.editingMessage?.copy(mode = MessageEditMode.CopyToComposer, isSubmitting = false),
                    error = editMessages.rewindUnsupported()
                )
            }
            text?.let { updateComposerDraft(agentId, sessionId, it) }
            return
        }
        val gatewayConfigId = installedGatewayConfigId
        val revision = gatewayConfigRevision
        val conversationRevision = activeConversationRevision
        _uiState.update {
            it.copy(
                editingMessage = it.editingMessage?.copy(isSubmitting = true),
                isLoading = if (regenerate) true else it.isLoading,
                error = null
            )
        }
        fun stillCurrent(): Boolean =
            revision == gatewayConfigRevision &&
                conversationRevision == activeConversationRevision &&
                !gatewayTransitionInProgress

        fun keepEditing(message: String) {
            _uiState.update {
                it.copy(
                    editingMessage = it.editingMessage?.copy(isSubmitting = false),
                    isLoading = if (regenerate) false else it.isLoading,
                    error = message
                )
            }
            text?.let { updateComposerDraft(agentId, sessionId, it) }
        }

        fun discarded() {
            // The conversation or gateway changed mid-flow: drop the result (a later history sync prunes
            // anything Hermes already removed) but never leave the banner stuck in "submitting".
            _uiState.update {
                it.copy(
                    editingMessage = it.editingMessage?.copy(isSubmitting = false),
                    isLoading = if (regenerate) false else it.isLoading
                )
            }
        }

        // Set once the flow reached an outcome (every branch below settles the banner itself, and the success
        // path hands over to startAgentTask). If the job ends without it (skipped by launchConnectionScoped,
        // or cancelled by a gateway activation mid-request) the completion handler settles it instead.
        val settled = java.util.concurrent.atomic.AtomicBoolean(false)
        val job = launchConnectionScoped {
            var entity = chatDao.getMessageById(userMessageId, gatewayConfigId)
            if (
                entity == null || entity.senderType != "USER" ||
                entity.agentId != agentId || entity.sessionId != sessionId
            ) {
                settled.set(true)
                if (stillCurrent()) {
                    _uiState.update {
                        it.copy(editingMessage = null, isLoading = false, error = editMessages.messageNoLongerEditable())
                    }
                    text?.let { updateComposerDraft(agentId, sessionId, it) }
                } else {
                    discarded()
                }
                return@launchConnectionScoped
            }
            if (entity.remoteMessageId == null) {
                runCatching { syncActiveHermesHistory(gatewayConfigId, agentId, sessionId) }
                entity = chatDao.getMessageById(userMessageId, gatewayConfigId) ?: entity
            }
            if (!stillCurrent()) {
                settled.set(true)
                discarded()
                return@launchConnectionScoped
            }
            val remoteId = entity.remoteMessageId
            if (remoteId == null) {
                settled.set(true)
                keepEditing(editMessages.messageStillSyncing())
                return@launchConnectionScoped
            }
            val clientRequestId = "rw_${java.util.UUID.randomUUID()}"
            val response = try {
                streamProcessor.rewindHermesSession(sessionId, remoteId, clientRequestId)
            } catch (error: com.universal.messenger.network.HermesRewindException) {
                if (!stillCurrent()) {
                    settled.set(true)
                    discarded()
                    return@launchConnectionScoped
                }
                when (error) {
                    is com.universal.messenger.network.HermesRewindException.Busy ->
                        keepEditing(editMessages.hermesBusy())
                    is com.universal.messenger.network.HermesRewindException.Diverged,
                    is com.universal.messenger.network.HermesRewindException.NothingToUndo -> {
                        runCatching { syncActiveHermesHistory(gatewayConfigId, agentId, sessionId) }
                        _uiState.update {
                            it.copy(
                                editingMessage = null,
                                isLoading = false,
                                error = editMessages.conversationChangedElsewhere()
                            )
                        }
                        text?.let { updateComposerDraft(agentId, sessionId, it) }
                    }
                    is com.universal.messenger.network.HermesRewindException.Unsupported -> {
                        _uiState.update {
                            it.copy(
                                editingMessage = it.editingMessage?.copy(
                                    mode = MessageEditMode.CopyToComposer,
                                    isSubmitting = false
                                ),
                                isLoading = false,
                                error = editMessages.rewindUnsupported()
                            )
                        }
                        text?.let { updateComposerDraft(agentId, sessionId, it) }
                    }
                    is com.universal.messenger.network.HermesRewindException.Unavailable ->
                        keepEditing(editMessages.hermesUnreachable())
                }
                settled.set(true)
                return@launchConnectionScoped
            }
            if (!stillCurrent()) {
                settled.set(true)
                discarded()
                return@launchConnectionScoped
            }
            chatDao.truncateConversationFrom(gatewayConfigId, agentId, sessionId, entity.timestamp, entity.id)
            val prompt = text ?: response.prefill.ifBlank { entity.textContent.orEmpty() }
            touchSession(gatewayConfigId, agentId, sessionId, prompt, System.currentTimeMillis())
            settled.set(true)
            _uiState.update { it.copy(editingMessage = null, isLoading = false, error = null) }
            if (!startAgentTask(prompt = prompt, targetAgentId = agentId, targetSessionId = sessionId)) {
                updateComposerDraft(agentId, sessionId, prompt)
                _uiState.update { it.copy(error = editMessages.rewoundButNotSent()) }
            }
        }
        rewindJob = job
        job.invokeOnCompletion {
            if (rewindJob === job) rewindJob = null
            if (settled.getAndSet(true)) return@invokeOnCompletion
            // Never started, or cancelled mid-request (a gateway activation cancels connection-scoped jobs):
            // release the banner and the regenerate spinner, and give the edited text back on the same gateway.
            _uiState.update {
                it.copy(
                    editingMessage = it.editingMessage?.copy(isSubmitting = false),
                    isLoading = if (regenerate) false else it.isLoading
                )
            }
            if (installedGatewayConfigId == gatewayConfigId) {
                text?.let { updateComposerDraft(agentId, sessionId, it) }
            }
        }
    }

    private fun executeSlashCommand(
        rawText: String,
        command: InputCommandChip,
        args: Map<String, String> = emptyMap(),
        targetAgentId: String? = null,
        targetSessionId: String? = null
    ) {
        newRunBlockReason()?.let { reason ->
            _uiState.update { it.copy(error = reason) }
            return
        }
        if (!requireConnectedActiveAgent()) return
        if (streamingJob?.isActive == true || cancellationJob?.isActive == true) {
            _uiState.update {
                it.copy(error = "Finish or stop the current run before starting a command.")
            }
            return
        }
        val runId = ++streamingRunId
        _uiState.update {
            it.copy(
                isLoading = true,
                error = null,
                streamingState = StreamingState.Loading,
                streamingText = ""
            )
        }
        streamingJob = viewModelScope.launch {
            val currentAgentId = targetAgentId ?: _uiState.value.activeAgentId
            val currentSessionId = targetSessionId ?: _uiState.value.activeSessionId
            val gatewayConfigId = installedGatewayConfigId
            val commandName = command.slashName ?: command.id.removePrefix("slash_")
            val canonicalCommand = "/$commandName"
            val trimmedRawText = rawText.trim()
            val rawCommandToken = trimmedRawText.substringBefore(" ")
            if (trimmedRawText.startsWith("/") && rawCommandToken != canonicalCommand) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        streamingText = "",
                        streamingState = StreamingState.Error("Command must match $canonicalCommand exactly."),
                        error = "Command must match $canonicalCommand exactly."
                    )
                }
                return@launch
            }
            val displayText = trimmedRawText.ifBlank { canonicalCommand }

            if (chatDao !== NoOpChatDao) {
                val timestamp = System.currentTimeMillis()
                chatDao.insertMessage(
                    ChatMessageEntity(
                        gatewayConfigId = gatewayConfigId,
                        agentId = currentAgentId,
                        sessionId = currentSessionId,
                        senderType = "COMMAND",
                        textContent = displayText,
                        cardId = null,
                        cardSchema = null,
                        timestamp = timestamp
                    )
                )
                touchSession(gatewayConfigId, currentAgentId, currentSessionId, displayText, timestamp)
            } else {
                _uiState.update { state ->
                    state.copy(messages = state.messages + ChatMessage.Command(displayText))
                }
            }

            try {
                val result = streamProcessor.executeSlashCommand(
                    agentId = currentAgentId,
                    sessionId = currentSessionId,
                    command = commandName,
                    rawText = displayText,
                    args = args
                )
                if (streamingRunId != runId) return@launch
                when (result.type.lowercase()) {
                    "send" -> {
                        val message = result.message ?: result.prompt ?: result.text
                        if (message.isNullOrBlank()) {
                            persistInlineCommandResult(
                                gatewayConfigId,
                                currentAgentId,
                                currentSessionId,
                                "Hermes did not provide a message for this command."
                            )
                        } else {
                            streamingJob = null
                            _uiState.update {
                                it.copy(isLoading = false, streamingText = "", streamingState = StreamingState.Idle)
                            }
                            startAgentTask(message)
                        }
                    }
                    "prefill" -> {
                        // T3-F2: Hermes /undo moved the last user turn back: fill the composer, never auto-send.
                        val prefill = result.prompt ?: result.message ?: ""
                        if (prefill.isNotBlank()) updateComposerDraft(currentAgentId, currentSessionId, prefill)
                        persistInlineCommandResult(
                            gatewayConfigId,
                            currentAgentId,
                            currentSessionId,
                            result.text ?: editMessages.undoPrefillFallback()
                        )
                        // Hermes just confirmed the undo, so an empty, complete history is authoritative here:
                        // undoing the only turn must remove its bubbles too (the generic sync never prunes
                        // on an empty page, in case Hermes answered with a transiently empty history).
                        runCatching {
                            syncActiveHermesHistory(
                                gatewayConfigId,
                                currentAgentId,
                                currentSessionId,
                                trustEmptyHistory = true
                            )
                        }
                    }
                    "session_changed" -> {
                        val remote = result.session
                        if (remote == null) {
                            persistInlineCommandResult(
                                gatewayConfigId,
                                currentAgentId,
                                currentSessionId,
                                result.message ?: "Hermes did not return the selected session."
                            )
                        } else {
                            upsertHermesSession(gatewayConfigId, remote)
                            runCatching { syncHermesSessionHistory(gatewayConfigId, remote) }
                            streamingJob = null
                            switchAgent(remote.agentId, remote.sessionId)
                        }
                    }
                    "session_picker" -> {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                streamingText = "",
                                streamingState = StreamingState.Idle,
                                showSessionPicker = true,
                                error = result.message
                            )
                        }
                    }
                    "unavailable" -> persistInlineCommandResult(
                        gatewayConfigId,
                        currentAgentId,
                        currentSessionId,
                        result.message ?: result.error ?: result.text ?: "This command is unavailable on mobile."
                    )
                    else -> persistInlineCommandResult(
                        gatewayConfigId,
                        currentAgentId,
                        currentSessionId,
                        result.text ?: result.prompt ?: result.message ?: "Command /$commandName completed."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (streamingRunId != runId) return@launch
                val errorText = "Unable to execute /$commandName: ${e.message ?: "Gateway unavailable"}"
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        streamingText = "",
                        streamingState = StreamingState.Error(errorText),
                        error = errorText
                    )
                }
            }
        }
    }

    private suspend fun persistInlineCommandResult(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        text: String
    ) {
        val resultText = text.trim().ifBlank { "Command completed." }
        val timestamp = System.currentTimeMillis()
        if (chatDao !== NoOpChatDao) {
            chatDao.insertMessage(
                ChatMessageEntity(
                    gatewayConfigId = gatewayConfigId,
                    agentId = agentId,
                    sessionId = sessionId,
                    senderType = "AGENT",
                    textContent = resultText,
                    cardId = null,
                    cardSchema = null,
                    timestamp = timestamp
                )
            )
            touchSession(gatewayConfigId, agentId, sessionId, resultText, timestamp)
        }
        _uiState.update { state ->
            state.copy(
                messages = if (chatDao === NoOpChatDao) {
                    state.messages + ChatMessage.AgentText(resultText, timestamp)
                } else {
                    state.messages
                },
                isLoading = false,
                streamingText = "",
                streamingState = StreamingState.Done(resultText),
                error = null
            )
        }
    }

    private fun requireConnectedActiveAgent(): Boolean {
        if (!requireStableGateway()) return false
        val state = _uiState.value
        if (state.availableAgents.any { it.agentId == state.activeAgentId }) return true
        if (chatDao === NoOpChatDao) return true
        _uiState.update { it.copy(error = "Connect an agent before sending a message.") }
        return false
    }

    private fun requireStableGateway(): Boolean {
        if (gatewayConfigurationReady && !gatewayTransitionInProgress) return true
        _uiState.update {
            it.copy(error = CONNECTION_UPDATING_MESSAGE)
        }
        return false
    }

    // region T4 conversation surfaces (notifications, shortcuts, widget)

    /** agentId to sessionId currently on screen (set from `MainActivity`), or null. */
    private var visibleConversation: Pair<String, String>? = null

    /** The T4 key of a conversation on the installed gateway; null when the ids are invalid. */
    fun conversationKeyFor(agentId: String, sessionId: String): com.universal.messenger.conversations.ConversationKey? =
        com.universal.messenger.conversations.ConversationKey.orNull(installedGatewayConfigId, agentId, sessionId)

    private fun surfaceKey(gatewayConfigId: String, agentId: String, sessionId: String) =
        com.universal.messenger.conversations.ConversationKey.orNull(gatewayConfigId, agentId, sessionId)

    private fun isConversationVisible(gatewayConfigId: String, agentId: String, sessionId: String): Boolean =
        gatewayConfigId == installedGatewayConfigId && visibleConversation == (agentId to sessionId)

    private fun surfaceAgentName(agentId: String): String {
        val state = _uiState.value
        return state.agentAliases[agentId]?.takeIf { it.isNotBlank() }
            ?: state.availableAgents.firstOrNull { it.agentId == agentId }?.name?.takeIf { it.isNotBlank() }
            ?: state.inboxSummaries.firstOrNull { it.agentId == agentId }?.agentName?.takeIf { it.isNotBlank() }
            ?: agentId
    }

    private fun surfaceConversationTitle(agentId: String, sessionId: String): String {
        val state = _uiState.value
        return state.inboxSummaries.firstOrNull { it.agentId == agentId && it.sessionId == sessionId }
            ?.sessionTitle?.takeIf { it.isNotBlank() }
            ?: state.availableSessions.firstOrNull { it.agentId == agentId && it.sessionId == sessionId }
                ?.title?.takeIf { it.isNotBlank() }
            ?: surfaceAgentName(agentId)
    }

    private fun onConversationVisibilityChanged(agentId: String?, sessionId: String?) {
        val next = if (!agentId.isNullOrBlank() && !sessionId.isNullOrBlank()) agentId to sessionId else null
        val previous = visibleConversation
        if (previous == next) return
        visibleConversation = next
        val gatewayConfigId = installedGatewayConfigId
        val now = System.currentTimeMillis()
        // Replies that arrived while the conversation was on screen have been seen.
        previous?.let { (previousAgent, previousSession) ->
            markConversationRead(gatewayConfigId, previousAgent, previousSession, now)
        }
        next?.let { (nextAgent, nextSession) ->
            markConversationRead(gatewayConfigId, nextAgent, nextSession, now)
            surfaceKey(gatewayConfigId, nextAgent, nextSession)?.let { surfaceEvents?.onConversationOpened(it) }
        }
    }

    private fun markConversationRead(gatewayConfigId: String, agentId: String, sessionId: String, readAt: Long) {
        viewModelScope.launch {
            if (chatDao !== NoOpChatDao) {
                try {
                    chatDao.markSessionRead(gatewayConfigId, agentId, sessionId, readAt)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.w("ChatViewModel", "Unable to mark the conversation read", error)
                }
            }
            surfaceKey(gatewayConfigId, agentId, sessionId)?.let { surfaceEvents?.onConversationRead(it) }
        }
    }

    /** A persisted agent reply: mark it read when on screen, otherwise notify (T4-F1). */
    private suspend fun reportAgentReply(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        text: String,
        timestamp: Long
    ) {
        if (text.isBlank()) return
        if (isConversationVisible(gatewayConfigId, agentId, sessionId)) {
            if (chatDao !== NoOpChatDao) chatDao.markSessionRead(gatewayConfigId, agentId, sessionId, timestamp)
            return
        }
        val key = surfaceKey(gatewayConfigId, agentId, sessionId) ?: return
        surfaceEvents?.onAgentReply(
            key,
            surfaceAgentName(agentId),
            surfaceConversationTitle(agentId, sessionId),
            text,
            timestamp
        )
    }

    private fun reportApprovalRequested(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        approvalTitle: String,
        timestamp: Long
    ) {
        if (isConversationVisible(gatewayConfigId, agentId, sessionId)) return
        val key = surfaceKey(gatewayConfigId, agentId, sessionId) ?: return
        surfaceEvents?.onApprovalRequested(
            key,
            surfaceAgentName(agentId),
            surfaceConversationTitle(agentId, sessionId),
            approvalTitle,
            timestamp
        )
    }

    private fun reportUserMessageSent(gatewayConfigId: String, agentId: String, sessionId: String) {
        val key = surfaceKey(gatewayConfigId, agentId, sessionId) ?: return
        surfaceEvents?.onUserMessageSent(key, surfaceAgentName(agentId), surfaceConversationTitle(agentId, sessionId))
    }

    // endregion

    private suspend fun touchSession(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        summary: String,
        timestamp: Long
    ) {
        chatDao.updateSessionSummary(
            gatewayConfigId = gatewayConfigId,
            agentId = agentId,
            sessionId = sessionId,
            summary = summary,
            lastActivityAt = timestamp
        )
    }

    private suspend fun upsertHermesSession(
        gatewayConfigId: String,
        remote: HermesSessionDto
    ): AgentSessionEntity {
        require(remote.sessionId.isNotBlank()) { "Hermes returned a blank stored session ID." }
        val existing = chatDao.getSession(gatewayConfigId, remote.agentId, remote.sessionId)
        val now = System.currentTimeMillis()
        val entity = AgentSessionEntity(
            gatewayConfigId = gatewayConfigId,
            agentId = remote.agentId,
            sessionId = remote.sessionId,
            title = remote.title.ifBlank { existing?.title ?: "Hermes conversation" },
            summary = remote.summary.ifBlank { existing?.summary.orEmpty() },
            status = remote.status.ifBlank { existing?.status ?: "active" },
            createdAt = remote.createdAt.remoteTimestampOrNull() ?: existing?.createdAt ?: now,
            lastActivityAt = remote.lastActivityAt.remoteTimestampOrNull()
                ?: existing?.lastActivityAt
                ?: remote.createdAt.remoteTimestampOrNull()
                ?: now,
            pinned = existing?.pinned ?: false,
            archived = existing?.archived ?: false,
            source = remote.source.ifBlank { "awwal" },
            parentSessionId = remote.parentSessionId,
            messageCount = remote.messageCount,
            isRemote = remote.isRemote,
            canDelete = remote.canDelete,
            remoteSyncedAt = existing?.remoteSyncedAt,
            // T4-F1: a newly synced session starts read; an existing one keeps its marker.
            lastReadAt = existing?.lastReadAt ?: now
        )
        chatDao.upsertSession(entity)
        return entity
    }

    private suspend fun upsertHermesSessions(gatewayConfigId: String, remote: List<HermesSessionDto>) {
        if (remote.isEmpty()) return
        chatDao.inTransaction { remote.forEach { upsertHermesSession(gatewayConfigId, it) } }
    }

    /**
     * @param trustEmptyHistory prune linked rows even when Hermes reports a complete but empty history. Only set
     * right after Hermes itself confirmed removing turns (a successful `/undo`); otherwise an empty page is
     * never treated as authoritative.
     */
    private suspend fun syncHermesSessionHistory(
        gatewayConfigId: String,
        session: HermesSessionDto,
        trustEmptyHistory: Boolean = false
    ) {
        var offset = 0
        var pageCount = 0
        var observedMessages = 0
        var complete = false
        val remoteIds = mutableSetOf<String>()
        while (pageCount++ < MAX_REMOTE_HISTORY_PAGES) {
            val page = streamProcessor.getHermesSessionMessages(
                sessionId = session.sessionId,
                offset = offset,
                limit = REMOTE_HISTORY_PAGE_SIZE
            )
            if (page.sessionId != session.sessionId) {
                throw IllegalStateException("Hermes history returned a different stored session ID.")
            }
            val entities = page.messages.mapIndexedNotNull { index, message ->
                message.toChatMessageEntity(
                    gatewayConfigId = gatewayConfigId,
                    agentId = session.agentId,
                    sessionId = session.sessionId,
                    fallbackTimestamp = (session.createdAt.remoteTimestampOrNull() ?: 0L) + offset + index
                )
            }
            // One transaction per page: one disk sync and one UI update instead of up to 200.
            chatDao.inTransaction { entities.forEach { entity -> reconcileRemoteMessage(entity) } }
            page.messages.forEach { message -> message.id.trim().takeIf { it.isNotEmpty() }?.let(remoteIds::add) }
            observedMessages += page.messages.size
            if (!page.hasMore) {
                complete = true
                break
            }
            val next = page.nextOffset ?: (offset + page.messages.size)
            if (next <= offset) throw IllegalStateException("Hermes history pagination did not advance.")
            offset = next
        }
        if (complete && (remoteIds.isNotEmpty() || (trustEmptyHistory && observedMessages == 0))) {
            // T3-F2: Hermes is authoritative. Linked rows that no longer exist remotely (rewind, /undo on
            // another surface, process death between rewind and local truncate) are removed. Unlinked rows
            // (local notices, failed/queued sends, command echoes) are never pruned.
            val stale = chatDao.getLinkedRemoteIds(gatewayConfigId, session.agentId, session.sessionId)
                .filter { it.remoteMessageId !in remoteIds }
                .map { it.id }
            if (stale.isNotEmpty()) chatDao.deleteMessagesByIds(gatewayConfigId, stale)
        }
        chatDao.markSessionRemoteSynced(
            gatewayConfigId = gatewayConfigId,
            agentId = session.agentId,
            sessionId = session.sessionId,
            remoteSyncedAt = System.currentTimeMillis(),
            messageCount = maxOf(session.messageCount, observedMessages)
        )
    }

    /** Re-syncs the stored history of a native Hermes session already known locally. */
    private suspend fun syncActiveHermesHistory(
        gatewayConfigId: String,
        agentId: String,
        sessionId: String,
        trustEmptyHistory: Boolean = false
    ) {
        if (chatDao === NoOpChatDao) return
        val local = chatDao.getSession(gatewayConfigId, agentId, sessionId)
        if (local?.isRemote != true) return
        syncHermesSessionHistory(
            gatewayConfigId,
            HermesSessionDto(
                agentId = agentId,
                sessionId = sessionId,
                title = local.title,
                messageCount = local.messageCount,
                createdAt = kotlinx.serialization.json.JsonPrimitive(local.createdAt),
                isRemote = true,
                canDelete = local.canDelete
            ),
            trustEmptyHistory = trustEmptyHistory
        )
    }

    private suspend fun reconcileRemoteMessage(remote: ChatMessageEntity) {
        val remoteId = remote.remoteMessageId ?: return
        if (
            chatDao.getMessageByRemoteId(
                remote.gatewayConfigId,
                remote.agentId,
                remote.sessionId,
                remoteId
            ) != null
        ) return
        val localMatch = chatDao.findUnlinkedMatchingMessage(
            gatewayConfigId = remote.gatewayConfigId,
            agentId = remote.agentId,
            sessionId = remote.sessionId,
            senderType = remote.senderType,
            textContent = remote.textContent.orEmpty()
        )
        if (localMatch != null) {
            runCatching { chatDao.linkRemoteMessageId(localMatch.id, remoteId) }
                .onFailure { chatDao.insertRemoteMessages(listOf(remote)) }
        } else {
            chatDao.insertRemoteMessages(listOf(remote))
        }
    }

    private suspend fun ensureSessionExists(gatewayConfigId: String, agentId: String): Boolean {
        val dao = chatDao
        if (dao.getSessionsForAgent(gatewayConfigId, agentId).first().isNotEmpty()) return true

        val now = System.currentTimeMillis()
        val agent = dao.getAgents(gatewayConfigId).first().firstOrNull { it.agentId == agentId }
            ?: return false
        dao.upsertSession(
            AgentSessionEntity(
                gatewayConfigId = gatewayConfigId,
                agentId = agentId,
                sessionId = defaultSessionId(agentId),
                title = agent.name,
                summary = agent.description,
                status = "active",
                createdAt = now,
                lastActivityAt = now,
                lastReadAt = now
            )
        )
        return true
    }

    companion object {
        private const val NO_DELIVERY_CLAIM = Long.MIN_VALUE
        private const val DELIVERY_CLAIM_HEARTBEAT_MILLIS = 60_000L
        private const val HERMES_AGENT_ID = "hermes"
        private const val REMOTE_HISTORY_PAGE_SIZE = 200
        private const val MAX_REMOTE_HISTORY_PAGES = 100
        private const val CONNECTION_UPDATING_MESSAGE =
            "Connection is updating. Try again when the gateway check finishes."
        private val Json = kotlinx.serialization.json.Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

    }
}

internal fun appendTextFrameChunk(buffer: StringBuilder, chunk: String): String {
    buffer.append(chunk)
    return buffer.toString()
}

private const val STREAM_UI_FLUSH_MILLIS = 50L
private const val RUN_PERSISTENCE_FLUSH_MILLIS = 250L
private const val RUN_RECOVERY_INITIAL_POLL_MILLIS = 2_000L
private const val RUN_RECOVERY_BACKOFF_POLL_MILLIS = 5_000L
private const val RUN_RECOVERY_WINDOW_MILLIS = 5 * 60 * 1_000L
private const val RUN_RECOVERY_ABSOLUTE_WINDOW_MILLIS = 15 * 60 * 1_000L

private fun JsonObject.toStringMap(): Map<String, String> = entries.associate { (key, value) ->
    key to value.safeStringValue()
}

private fun JsonElement.safeStringValue(): String = runCatching { jsonPrimitive.contentOrNull }.getOrNull()
    ?: toString().trim().take(240)

internal fun actionFrameToPendingApproval(
    actionPayload: ActionFramePayload,
    agentId: String,
    sessionId: String,
    requestedAt: Long
): PendingActionApproval {
    val approvalId = actionPayload.approvalId ?: actionPayload.actionId
    val basePayload = buildMap {
        actionPayload.runId?.let { put("runId", it) }
        put("approvalId", approvalId)
        put("actionId", actionPayload.actionId)
        put("decision", "approve")
        actionPayload.payload?.toStringMap()?.forEach { (key, value) -> putIfAbsent(key, value) }
    }
    return PendingActionApproval(
        action = "approval.respond",
        payload = basePayload,
        rejectPayload = basePayload + ("decision" to "deny"),
        agentId = agentId,
        sessionId = sessionId,
        requestedAt = requestedAt,
        title = actionPayload.title ?: "Approval needed",
        description = actionPayload.prompt ?: actionPayload.description ?: "Hermes requests approval before continuing."
    )
}

internal fun PendingActionApproval.toApprovalRunStep(
    runId: String?,
    timestamp: Long
): ThoughtFramePayload = ThoughtFramePayload(
    state = "WAITING_APPROVAL",
    activity = title,
    thought = description,
    category = "approval",
    runId = runId,
    eventId = payload["approvalId"] ?: payload["actionId"] ?: "approval-$timestamp",
    timestampMillis = timestamp,
    metadata = buildJsonObject {
        put(PENDING_APPROVAL_METADATA_KEY, Json.encodeToJsonElement(this@toApprovalRunStep))
    }
)

internal fun List<ThoughtFramePayload>.restoredPendingApproval(): PendingActionApproval? =
    asReversed().firstNotNullOfOrNull { step ->
        step.metadata?.get(PENDING_APPROVAL_METADATA_KEY)?.let { encoded ->
            runCatching { Json.decodeFromJsonElement<PendingActionApproval>(encoded) }.getOrNull()
        }
    }

private fun defaultSessionId(agentId: String): String = "default"

internal fun conversationDraftKey(agentId: String, sessionId: String): String = "$agentId:$sessionId"

private const val PENDING_APPROVAL_METADATA_KEY = "awwalPendingApproval"

private data class PersistedRunPresentation(
    val activity: RunActivityUiState?,
    val pendingApproval: PendingActionApproval?
)

private fun ChatMessageEntity.toChatMessage(): ChatMessage = when (senderType) {
    "USER" -> ChatMessage.User(
        text = textContent.orEmpty(),
        messageId = id,
        deliveryStatus = deliveryStatus,
        retryCount = retryCount,
        timestamp = timestamp
    )
    "COMMAND" -> ChatMessage.Command(textContent.orEmpty(), timestamp)
    "AGENT" -> ChatMessage.AgentText(textContent.orEmpty(), timestamp, id)
    "UI" -> ChatMessage.GenerativeUiCard(
        cardId = cardId.orEmpty(),
        schema = cardSchema
            ?.let { schema -> runCatching { Json.decodeFromString<JsonObject>(schema) }.getOrNull() }
            ?: JsonObject(emptyMap()),
        timestamp = timestamp
    )
    else -> ChatMessage.AgentText(textContent.orEmpty(), timestamp)
}
