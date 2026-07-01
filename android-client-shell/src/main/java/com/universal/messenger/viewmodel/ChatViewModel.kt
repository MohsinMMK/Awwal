package com.universal.messenger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universal.messenger.db.*
import com.universal.messenger.model.*
import com.universal.messenger.network.AgentCommandDto
import com.universal.messenger.network.AuditEventDto
import com.universal.messenger.network.ConnectedAgentDto
import com.universal.messenger.network.ConnectionBundleParser
import com.universal.messenger.network.SetupDiscoverResponse
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.prefs.GatewayPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

// MVI UI State representing the Chat timeline and active states
data class PendingActionApproval(
    val action: String,
    val payload: Map<String, String>,
    val agentId: String,
    val sessionId: String,
    val requestedAt: Long
)

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val activeThoughts: List<ThoughtFramePayload> = emptyList(),
    val activeGenerativeUi: JsonObject? = null,
    val streamingText: String = "",
    val streamingState: StreamingState = StreamingState.Idle,
    val isLoading: Boolean = false,
    val error: String? = null,
    val activeAgentId: String = "hermes",
    val activeSessionId: String = "default",
    val availableAgents: List<AgentEntity> = emptyList(),
    val inboxSummaries: List<AgentInboxSummary> = emptyList(),
    val availableSessions: List<AgentSessionEntity> = emptyList(),
    val vaultUnlocked: Boolean = false,
    val vaultPairingTokens: List<VaultPairingTokenUi> = emptyList(),
    val lastGeneratedPairingToken: String? = null,
    val activeAgentCommands: List<InputCommandChip> = HermesCommandChips,
    val thoughtDisplayMode: ThoughtDisplayMode = ThoughtDisplayMode.LivePipeline,
    val gatewayBaseUrl: String = "",
    val defaultGatewayBaseUrl: String = "",
    val gatewayApiKey: String = "",
    val defaultGatewayApiKey: String = "",
    val gatewayConnectionStatus: GatewayConnectionStatus = GatewayConnectionStatus.Unknown,
    val usesMockStreamFallback: Boolean = false,
    val showOnboarding: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val setupHermesReady: Boolean = false,
    val setupDiscover: SetupDiscoverResponse? = null,
    val setupDiscoverError: String? = null,
    val pendingActionApproval: PendingActionApproval? = null,
    val auditEvents: List<AuditEventDto> = emptyList(),
    val auditLogLoading: Boolean = false,
    val auditLogError: String? = null,
    val pendingShareText: String? = null,
    val pendingShareAttachment: InputAttachment? = null,
    val inboxSearchQuery: String = "",
    val inboxFilter: com.universal.messenger.model.InboxFilter = com.universal.messenger.model.InboxFilter.All
)

enum class GatewayConnectionStatus {
    Unknown,
    Checking,
    Online,
    Offline
}

data class VaultPairingTokenUi(
    val tokenId: String,
    val label: String,
    val token: String,
    val agentType: String,
    val capabilities: List<String>,
    val createdAt: Long,
    val claimedAt: Long? = null,
    val revokedAt: Long? = null
)

// Represents cached chat messages in the timeline
sealed interface ChatMessage {
    data class User(
        val text: String,
        val messageId: Int = 0,
        val deliveryStatus: String = "sent",
        val retryCount: Int = 0
    ) : ChatMessage
    data class Command(val text: String) : ChatMessage
    data class AgentText(val text: String) : ChatMessage
    data class GenerativeUiCard(val cardId: String, val schema: JsonObject) : ChatMessage
}

// MVI Intents representing user actions
sealed interface ChatIntent {
    data class SendMessage(val prompt: String, val attachments: List<InputAttachment> = emptyList()) : ChatIntent
    data class ExecuteSlashCommand(
        val rawText: String,
        val command: InputCommandChip,
        val args: Map<String, String> = emptyMap()
    ) : ChatIntent
    data class RequestActionApproval(val action: String, val payload: Map<String, String>) : ChatIntent
    data class ExecuteUiAction(val action: String, val payload: Map<String, String>) : ChatIntent
    data object ApprovePendingAction : ChatIntent
    data object RejectPendingAction : ChatIntent
    data class SwitchAgent(val agentId: String) : ChatIntent
    data class OpenChat(val agentId: String, val sessionId: String? = null) : ChatIntent
    data class StartNewSession(val agentId: String) : ChatIntent
    data class RenameSession(val agentId: String, val sessionId: String, val title: String) : ChatIntent
    data class DeleteSession(val agentId: String, val sessionId: String) : ChatIntent
    data class RetryMessage(val messageId: Int) : ChatIntent
    data object RetryFailedMessages : ChatIntent
    data class DeleteMessage(val messageId: Int) : ChatIntent
    data class ApplySharedContent(
        val text: String = "",
        val attachment: InputAttachment? = null
    ) : ChatIntent
    data object ClearPendingShare : ChatIntent
    data class SetInboxSearchQuery(val query: String) : ChatIntent
    data class SetInboxFilter(val filter: com.universal.messenger.model.InboxFilter) : ChatIntent
    data class SetSessionPinned(val agentId: String, val sessionId: String, val pinned: Boolean) : ChatIntent
    data class SetSessionArchived(val agentId: String, val sessionId: String, val archived: Boolean) : ChatIntent
    data class RegisterAgent(val name: String, val endpoint: String, val description: String) : ChatIntent
    data class ConnectAgent(val name: String, val endpoint: String, val apiKey: String) : ChatIntent
    data class RefreshAgentHealth(val agentId: String) : ChatIntent
    data class RemoveAgent(val agentId: String) : ChatIntent
    data object OpenHome : ChatIntent
    data object OpenAgents : ChatIntent
    data object OpenVault : ChatIntent
    data object OpenSettings : ChatIntent
    data class UpdateGatewayBaseUrl(val baseUrl: String) : ChatIntent
    data class UpdateGatewayApiKey(val apiKey: String) : ChatIntent
    data class UpdateGatewayCredentials(val baseUrl: String, val apiKey: String) : ChatIntent
    data object ResetGatewayBaseUrl : ChatIntent
    data object ResetGatewayApiKey : ChatIntent
    data object RefreshGatewayConnectionStatus : ChatIntent
    data object RefreshAuditEvents : ChatIntent
    data object ConnectHermesOneTap : ChatIntent
    data class ApplyConnectionBundle(
        val gatewayUrl: String,
        val gatewayApiKey: String,
        val agentId: String = "hermes"
    ) : ChatIntent
    data class ApplyConnectionLink(val rawLink: String) : ChatIntent
    data object CompleteOnboarding : ChatIntent
    data object ShowOnboarding : ChatIntent
    data object DismissOnboarding : ChatIntent
    data object UnlockVault : ChatIntent
    data object LockVault : ChatIntent
    data class GeneratePairingToken(
        val label: String,
        val agentType: String,
        val capabilities: List<String>
    ) : ChatIntent
    data class RevokePairingToken(val tokenId: String) : ChatIntent
    data class UpdatePairingToken(
        val tokenId: String,
        val label: String,
        val agentType: String,
        val capabilities: List<String>
    ) : ChatIntent
    data class RegeneratePairingToken(val tokenId: String) : ChatIntent
    data object ClearGeneratedPairingToken : ChatIntent
    data object CancelStreaming : ChatIntent
    data class SetThoughtDisplayMode(val mode: ThoughtDisplayMode) : ChatIntent
}

class ChatViewModel(
    private val streamProcessor: StreamProcessor,
    private val gatewayAuthProvider: com.universal.messenger.network.GatewayAuthProvider,
    private val chatDao: ChatDao? = null,
    private val gatewayPreferences: GatewayPreferences? = null,
    private val defaultGatewayBaseUrl: String = "",
    private val defaultGatewayApiKey: String = "",
    private val usesMockStreamFallback: Boolean = false,
    private val retryScheduler: ((Int) -> Unit)? = null,
    private val deliveryNotifier: ((agentName: String, preview: String, queued: Boolean) -> Unit)? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var messageCollectionJob: kotlinx.coroutines.Job? = null
    private var thoughtCollectionJob: kotlinx.coroutines.Job? = null
    private var sessionCollectionJob: kotlinx.coroutines.Job? = null
    private var inboxCollectionJob: kotlinx.coroutines.Job? = null
    private var streamingJob: kotlinx.coroutines.Job? = null
    private var streamingRunId: Long = 0L

    init {
        gatewayAuthProvider.apiKey = defaultGatewayApiKey
        _uiState.update {
            it.copy(
                defaultGatewayBaseUrl = defaultGatewayBaseUrl,
                gatewayBaseUrl = defaultGatewayBaseUrl,
                defaultGatewayApiKey = defaultGatewayApiKey,
                gatewayApiKey = defaultGatewayApiKey,
                usesMockStreamFallback = usesMockStreamFallback
            )
        }
        gatewayPreferences?.let { preferences ->
            viewModelScope.launch {
                preferences.gatewayBaseUrlOverride.collect { override ->
                    val effectiveUrl = override ?: defaultGatewayBaseUrl
                    streamProcessor.updateGatewayBaseUrl(effectiveUrl)
                    _uiState.update { state ->
                        state.copy(gatewayBaseUrl = effectiveUrl, error = null)
                    }
                    refreshGatewayConnectionStatus()
                    refreshSetupDiscover()
                }
            }
            viewModelScope.launch {
                runCatching { preferences.migrateGatewayApiKeyToEncryptedStore() }
                    .onFailure { error ->
                        _uiState.update { state ->
                            state.copy(error = "Secure key migration failed: ${error.message}")
                        }
                    }
                preferences.gatewayApiKeyOverride.collect { override ->
                    val effectiveKey = override ?: defaultGatewayApiKey
                    gatewayAuthProvider.apiKey = effectiveKey
                    _uiState.update { state ->
                        state.copy(gatewayApiKey = effectiveKey, error = null)
                    }
                    refreshGatewayConnectionStatus()
                    refreshSetupDiscover()
                }
            }
            viewModelScope.launch {
                preferences.onboardingCompleted.collect { completed ->
                    _uiState.update { state ->
                        state.copy(
                            onboardingCompleted = completed,
                            showOnboarding = !completed && state.showOnboarding
                        )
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

        chatDao?.let { dao ->
            viewModelScope.launch {
                if (!usesMockStreamFallback) {
                    dao.deleteDevMockAgents()
                }
                launch {
                    dao.getAgents().collect { agents ->
                        val resolvedAgents = if (agents.isEmpty()) {
                            val fallbackAgents = if (usesMockStreamFallback) defaultDevAgents else emptyList()
                            runCatching { streamProcessor.listConnectedAgents() }
                                .getOrDefault(fallbackAgents)
                                .map { it.toAgentEntity() }
                                .also { discoveredAgents ->
                                    discoveredAgents.forEach { dao.insertAgent(it) }
                                }
                        } else {
                            agents
                        }
                        _uiState.update { it.copy(availableAgents = resolvedAgents) }
                        refreshAgentCommands(_uiState.value.activeAgentId)
                    }
                }
                inboxCollectionJob = launch {
                    dao.getInboxSummaries().collect { summaries ->
                        _uiState.update { it.copy(inboxSummaries = summaries) }
                    }
                }
                observeSessions(_uiState.value.activeAgentId)
                observeMessagesAndThoughts(_uiState.value.activeAgentId, _uiState.value.activeSessionId)
            }
        }
    }

    private fun observeSessions(agentId: String) {
        val dao = chatDao ?: return

        sessionCollectionJob?.cancel()
        sessionCollectionJob = viewModelScope.launch {
            ensureSessionExists(agentId)
            dao.getSessionsForAgent(agentId).collect { sessions ->
                var nextSessionId = _uiState.value.activeSessionId
                var shouldResubscribe = false
                _uiState.update { state ->
                    nextSessionId = sessions.firstOrNull { it.sessionId == state.activeSessionId }?.sessionId
                        ?: sessions.firstOrNull()?.sessionId
                        ?: state.activeSessionId
                    shouldResubscribe = nextSessionId != state.activeSessionId
                    state.copy(
                        availableSessions = sessions,
                        activeSessionId = nextSessionId
                    )
                }
                if (shouldResubscribe) {
                    observeMessagesAndThoughts(agentId, nextSessionId)
                }
            }
        }
    }

    private fun observeMessagesAndThoughts(agentId: String, sessionId: String) {
        val dao = chatDao ?: return
        
        messageCollectionJob?.cancel()
        messageCollectionJob = viewModelScope.launch {
            dao.getMessages(agentId, sessionId).collect { entities ->
                val mappedMessages = entities.map { entity ->
                    when (entity.senderType) {
                        "USER" -> ChatMessage.User(
                            text = entity.textContent ?: "",
                            messageId = entity.id,
                            deliveryStatus = entity.deliveryStatus,
                            retryCount = entity.retryCount
                        )
                        "COMMAND" -> ChatMessage.Command(entity.textContent ?: "")
                        "AGENT" -> ChatMessage.AgentText(entity.textContent ?: "")
                        "UI" -> {
                            val schemaObj = try {
                                entity.cardSchema?.let {
                                    Json.decodeFromString<JsonObject>(it)
                                } ?: JsonObject(emptyMap())
                            } catch (e: Exception) {
                                JsonObject(emptyMap())
                            }
                            ChatMessage.GenerativeUiCard(
                                cardId = entity.cardId ?: "",
                                schema = schemaObj
                            )
                        }
                        else -> ChatMessage.AgentText(entity.textContent ?: "")
                    }
                }
                _uiState.update { it.copy(messages = mappedMessages) }
            }
        }

        thoughtCollectionJob?.cancel()
        thoughtCollectionJob = viewModelScope.launch {
            dao.getThoughts(agentId, sessionId).collect { entities ->
                val mappedThoughts = entities.map { entity ->
                    ThoughtFramePayload(
                        state = entity.state,
                        activity = entity.activity,
                        thought = entity.thought,
                        connector = entity.connector
                    )
                }
                _uiState.update { it.copy(activeThoughts = mappedThoughts) }
            }
        }
    }

    private fun switchAgent(agentId: String, sessionId: String? = null) {
        cancelStreaming()
        val nextSessionId = sessionId ?: _uiState.value.availableSessions.firstOrNull { it.agentId == agentId }?.sessionId
            ?: defaultSessionId(agentId)
        _uiState.update {
            it.copy(
                activeAgentId = agentId,
                activeSessionId = nextSessionId,
                messages = emptyList(),
                activeThoughts = emptyList(),
                activeGenerativeUi = null,
                streamingText = "",
                streamingState = StreamingState.Idle,
                isLoading = false,
                error = null
            )
        }
        observeSessions(agentId)
        observeMessagesAndThoughts(agentId, nextSessionId)
        refreshAgentCommands(agentId)
    }

    private fun refreshAgentCommands(agentId: String) {
        viewModelScope.launch {
            val commands = runCatching { streamProcessor.listAgentCommands(agentId) }
                .getOrDefault(emptyList())
                .toInputCommandChips()
                .ifEmpty { HermesCommandChips }
            if (_uiState.value.activeAgentId == agentId) {
                _uiState.update { it.copy(activeAgentCommands = commands) }
            }
        }
    }

    private fun refreshAgentHealth(agentId: String) {
        val dao = chatDao
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            val result = runCatching { streamProcessor.listConnectedAgents() }
            result.onSuccess { agents ->
                val entities = agents.map { it.toAgentEntity() }
                dao?.let { database -> entities.forEach { database.insertAgent(it) } }
                _uiState.update { state ->
                    state.copy(
                        availableAgents = if (entities.isNotEmpty()) entities.sortedBy { it.agentId } else state.availableAgents,
                        isLoading = false,
                        error = null
                    )
                }
                refreshAgentCommands(agentId)
            }.onFailure { error ->
                _uiState.update {
                    it.copy(isLoading = false, error = "Unable to refresh agent health: ${error.message}")
                }
            }
        }
    }

    private fun removeAgent(agentId: String) {
        val dao = chatDao ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                runCatching { streamProcessor.deleteAgent(agentId) }
                    .getOrElse { error ->
                        if (!usesMockStreamFallback) throw error
                    }
                dao.deleteAgentData(agentId)
                _uiState.update { state ->
                    val remaining = state.availableAgents.filterNot { it.agentId == agentId }
                    val nextAgent = remaining.firstOrNull()
                    state.copy(
                        availableAgents = remaining,
                        activeAgentId = nextAgent?.agentId.orEmpty(),
                        activeSessionId = nextAgent?.let { defaultSessionId(it.agentId) }.orEmpty(),
                        activeAgentCommands = emptyList(),
                        isLoading = false,
                        error = null
                    )
                }
                val nextAgentId = _uiState.value.activeAgentId
                if (nextAgentId.isNotBlank()) {
                    observeSessions(nextAgentId)
                    observeMessagesAndThoughts(nextAgentId, _uiState.value.activeSessionId)
                    refreshAgentCommands(nextAgentId)
                }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = "Unable to remove agent: ${error.message}")
                }
            }
        }
    }

    private fun registerAgent(name: String, endpoint: String, description: String) {
        val dao = chatDao ?: return
        viewModelScope.launch {
            val agentId = name.lowercase().replace(" ", "_")
            val newAgent = AgentEntity(
                agentId = agentId,
                name = name,
                avatarUrl = "",
                description = description,
                endpoint = endpoint
            )
            dao.insertAgent(newAgent)
        }
    }

    private fun connectAgent(name: String, endpoint: String, apiKey: String) {
        val dao = chatDao ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val connected = streamProcessor.connectAgent(name, endpoint, apiKey)
                val connectedEntity = connected.toAgentEntity()
                val now = System.currentTimeMillis()
                dao.insertAgent(connectedEntity)
                dao.upsertSession(
                    AgentSessionEntity(
                        agentId = connected.agentId,
                        sessionId = defaultSessionId(connected.agentId),
                        title = connected.name,
                        summary = connected.description,
                        status = "active",
                        createdAt = now,
                        lastActivityAt = now
                    )
                )
                _uiState.update { state ->
                    state.copy(
                        activeAgentId = connected.agentId,
                        activeSessionId = defaultSessionId(connected.agentId),
                        availableAgents = (state.availableAgents.filterNot { it.agentId == connected.agentId } + connectedEntity)
                            .sortedBy { it.agentId },
                        isLoading = false,
                        error = null
                    )
                }
                observeSessions(connected.agentId)
                observeMessagesAndThoughts(connected.agentId, defaultSessionId(connected.agentId))
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "Unable to connect agent: ${e.message}"
                    )
                }
            }
        }
    }

    private fun updateGatewayBaseUrl(baseUrl: String) {
        val normalized = baseUrl.trim().trimEnd('/')
        if (normalized.isBlank()) {
            _uiState.update { it.copy(error = "Gateway URL cannot be empty.") }
            return
        }
        viewModelScope.launch {
            try {
                gatewayPreferences?.setGatewayBaseUrlOverride(normalized)
                    ?: run {
                        streamProcessor.updateGatewayBaseUrl(normalized)
                        _uiState.update { it.copy(gatewayBaseUrl = normalized, error = null) }
                        refreshGatewayConnectionStatus()
                    }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(error = "Unable to save gateway URL: ${error.message}")
                }
            }
        }
    }

    private fun resetGatewayBaseUrl() {
        viewModelScope.launch {
            try {
                gatewayPreferences?.clearGatewayBaseUrlOverride()
                    ?: run {
                        streamProcessor.updateGatewayBaseUrl(defaultGatewayBaseUrl)
                        _uiState.update {
                            it.copy(
                                gatewayBaseUrl = defaultGatewayBaseUrl,
                                error = null
                            )
                        }
                        refreshGatewayConnectionStatus()
                    }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(error = "Unable to reset gateway URL: ${error.message}")
                }
            }
        }
    }

    private fun refreshGatewayConnectionStatus() {
        viewModelScope.launch {
            _uiState.update { it.copy(gatewayConnectionStatus = GatewayConnectionStatus.Checking) }
            val online = runCatching { streamProcessor.probeGatewayHealth() }.getOrDefault(false)
            _uiState.update {
                it.copy(
                    gatewayConnectionStatus = if (online) {
                        GatewayConnectionStatus.Online
                    } else {
                        GatewayConnectionStatus.Offline
                    }
                )
            }
            if (online) {
                refreshSetupDiscover()
            }
        }
    }

    private fun refreshSetupDiscover() {
        viewModelScope.launch {
            runCatching { streamProcessor.fetchSetupDiscover() }
                .onSuccess { discover ->
                    _uiState.update {
                        it.copy(
                            setupDiscover = discover,
                            setupDiscoverError = null,
                            setupHermesReady = discover.hermes.registered || discover.hermes.bridgeReady,
                            error = null
                        )
                    }
                    discover.agents.forEach { agent ->
                        chatDao?.insertAgent(agent.toAgentEntity())
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            setupDiscoverError = error.message ?: "Unable to load gateway discover."
                        )
                    }
                }
        }
    }

    private fun refreshAuditEvents() {
        viewModelScope.launch {
            _uiState.update { it.copy(auditLogLoading = true, auditLogError = null) }
            runCatching { streamProcessor.listAuditEvents(limit = 50) }
                .onSuccess { events ->
                    _uiState.update {
                        it.copy(
                            auditEvents = events,
                            auditLogLoading = false,
                            auditLogError = null
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            auditLogLoading = false,
                            auditLogError = error.message ?: "Unable to load audit log."
                        )
                    }
                }
        }
    }

    private fun updateGatewayApiKey(apiKey: String) {
        viewModelScope.launch {
            try {
                gatewayPreferences?.setGatewayApiKeyOverride(apiKey.trim())
                    ?: run {
                        gatewayAuthProvider.apiKey = apiKey.trim()
                        _uiState.update { it.copy(gatewayApiKey = apiKey.trim(), error = null) }
                        refreshGatewayConnectionStatus()
                    }
            } catch (error: Exception) {
                _uiState.update { it.copy(error = "Unable to save access key: ${error.message}") }
            }
        }
    }

    private fun updateGatewayCredentials(baseUrl: String, apiKey: String) {
        updateGatewayBaseUrl(baseUrl)
        updateGatewayApiKey(apiKey)
    }

    private fun resetGatewayApiKey() {
        viewModelScope.launch {
            try {
                gatewayPreferences?.clearGatewayApiKeyOverride()
                    ?: run {
                        gatewayAuthProvider.apiKey = defaultGatewayApiKey
                        _uiState.update {
                            it.copy(gatewayApiKey = defaultGatewayApiKey, error = null)
                        }
                        refreshGatewayConnectionStatus()
                    }
            } catch (error: Exception) {
                _uiState.update { it.copy(error = "Unable to reset access key: ${error.message}") }
            }
        }
    }

    private fun connectHermesOneTap() {
        val dao = chatDao ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val connected = streamProcessor.connectHermesViaGateway()
                val connectedEntity = connected.toAgentEntity()
                persistConnectedAgent(dao, connected)
                _uiState.update { state ->
                    state.copy(
                        activeAgentId = connected.agentId,
                        activeSessionId = defaultSessionId(connected.agentId),
                        availableAgents = (state.availableAgents.filterNot { it.agentId == connected.agentId } + connectedEntity)
                            .sortedBy { it.agentId },
                        isLoading = false,
                        setupHermesReady = true,
                        error = null
                    )
                }
                observeSessions(connected.agentId)
                observeMessagesAndThoughts(connected.agentId, defaultSessionId(connected.agentId))
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "Unable to add Hermes: ${error.message}"
                    )
                }
            }
        }
    }

    private suspend fun persistConnectedAgent(dao: ChatDao, connected: ConnectedAgentDto) {
        val now = System.currentTimeMillis()
        dao.insertAgent(connected.toAgentEntity())
        dao.upsertSession(
            AgentSessionEntity(
                agentId = connected.agentId,
                sessionId = defaultSessionId(connected.agentId),
                title = connected.name,
                summary = connected.description,
                status = "active",
                createdAt = now,
                lastActivityAt = now
            )
        )
    }

    private fun applyConnectionBundle(gatewayUrl: String, gatewayApiKey: String, agentId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                if (gatewayUrl.isNotBlank()) {
                    gatewayPreferences?.setGatewayBaseUrlOverride(gatewayUrl.trim().trimEnd('/'))
                    streamProcessor.updateGatewayBaseUrl(gatewayUrl.trim().trimEnd('/'))
                }
                if (gatewayApiKey.isNotBlank()) {
                    gatewayPreferences?.setGatewayApiKeyOverride(gatewayApiKey.trim())
                    gatewayAuthProvider.apiKey = gatewayApiKey.trim()
                }
                refreshGatewayConnectionStatus()
                if (agentId == "hermes") {
                    connectHermesOneTap()
                }
                _uiState.update { it.copy(isLoading = false) }
            } catch (error: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, error = "Unable to apply connection: ${error.message}")
                }
            }
        }
    }

    private fun applyConnectionLink(rawLink: String) {
        viewModelScope.launch {
            val parsed = ConnectionBundleParser.parsePaste(rawLink)
            if (parsed == null) {
                _uiState.update { it.copy(error = "That link does not look like an Awwal setup link.") }
                return@launch
            }
            if (parsed.setupCode.isNotBlank()) {
                _uiState.update { it.copy(isLoading = true, error = null) }
                try {
                    val redeemed = streamProcessor.redeemSetupCode(
                        code = parsed.setupCode,
                        gatewayBaseHint = parsed.gatewayUrl
                    )
                    applyConnectionBundle(
                        gatewayUrl = redeemed.gatewayUrl,
                        gatewayApiKey = redeemed.gatewayApiKey,
                        agentId = redeemed.agentId
                    )
                } catch (error: Exception) {
                    _uiState.update {
                        it.copy(isLoading = false, error = "Setup code failed: ${error.message}")
                    }
                }
                return@launch
            }
            applyConnectionBundle(
                gatewayUrl = parsed.gatewayUrl,
                gatewayApiKey = parsed.gatewayApiKey,
                agentId = parsed.agentId
            )
        }
    }

    private fun completeOnboarding() {
        viewModelScope.launch {
            gatewayPreferences?.setOnboardingCompleted(true)
            _uiState.update {
                it.copy(showOnboarding = false, onboardingCompleted = true, error = null)
            }
        }
    }

    fun handleIntent(intent: ChatIntent) {
        when (intent) {
            is ChatIntent.SendMessage -> startAgentTask(intent.prompt, intent.attachments)
            is ChatIntent.ExecuteSlashCommand -> executeSlashCommand(intent.rawText, intent.command, intent.args)
            is ChatIntent.SetInboxSearchQuery -> _uiState.update { it.copy(inboxSearchQuery = intent.query) }
            is ChatIntent.SetInboxFilter -> _uiState.update { it.copy(inboxFilter = intent.filter) }
            is ChatIntent.SetSessionPinned -> setSessionPinned(intent.agentId, intent.sessionId, intent.pinned)
            is ChatIntent.SetSessionArchived -> setSessionArchived(intent.agentId, intent.sessionId, intent.archived)
            is ChatIntent.RequestActionApproval -> requestActionApproval(intent.action, intent.payload)
            is ChatIntent.ExecuteUiAction -> dispatchAction(intent.action, intent.payload)
            ChatIntent.ApprovePendingAction -> approvePendingAction()
            ChatIntent.RejectPendingAction -> rejectPendingAction()
            is ChatIntent.SwitchAgent -> switchAgent(intent.agentId)
            is ChatIntent.OpenChat -> switchAgent(intent.agentId, intent.sessionId)
            is ChatIntent.StartNewSession -> startNewSession(intent.agentId)
            is ChatIntent.RenameSession -> renameSession(intent.agentId, intent.sessionId, intent.title)
            is ChatIntent.DeleteSession -> deleteSession(intent.agentId, intent.sessionId)
            is ChatIntent.RetryMessage -> retryMessage(intent.messageId)
            ChatIntent.RetryFailedMessages -> retryFailedMessages()
            is ChatIntent.DeleteMessage -> deleteMessage(intent.messageId)
            is ChatIntent.ApplySharedContent -> applySharedContent(intent.text, intent.attachment)
            ChatIntent.ClearPendingShare -> clearPendingShare()
            is ChatIntent.RegisterAgent -> registerAgent(intent.name, intent.endpoint, intent.description)
            is ChatIntent.ConnectAgent -> connectAgent(intent.name, intent.endpoint, intent.apiKey)
            is ChatIntent.RefreshAgentHealth -> refreshAgentHealth(intent.agentId)
            is ChatIntent.RemoveAgent -> removeAgent(intent.agentId)
            ChatIntent.OpenHome -> _uiState.update { it.copy() }
            ChatIntent.OpenAgents -> _uiState.update { it.copy() }
            ChatIntent.OpenVault -> _uiState.update { it.copy() }
            ChatIntent.OpenSettings -> _uiState.update { it.copy() }
            is ChatIntent.UpdateGatewayBaseUrl -> updateGatewayBaseUrl(intent.baseUrl)
            is ChatIntent.UpdateGatewayApiKey -> updateGatewayApiKey(intent.apiKey)
            is ChatIntent.UpdateGatewayCredentials -> updateGatewayCredentials(intent.baseUrl, intent.apiKey)
            ChatIntent.ResetGatewayBaseUrl -> resetGatewayBaseUrl()
            ChatIntent.ResetGatewayApiKey -> resetGatewayApiKey()
            ChatIntent.RefreshGatewayConnectionStatus -> refreshGatewayConnectionStatus()
            ChatIntent.RefreshAuditEvents -> refreshAuditEvents()
            ChatIntent.ConnectHermesOneTap -> connectHermesOneTap()
            is ChatIntent.ApplyConnectionBundle -> applyConnectionBundle(
                intent.gatewayUrl,
                intent.gatewayApiKey,
                intent.agentId
            )
            is ChatIntent.ApplyConnectionLink -> applyConnectionLink(intent.rawLink)
            ChatIntent.CompleteOnboarding -> completeOnboarding()
            ChatIntent.ShowOnboarding -> _uiState.update { it.copy(showOnboarding = true) }
            ChatIntent.DismissOnboarding -> _uiState.update { it.copy(showOnboarding = false) }
            ChatIntent.UnlockVault -> {
                _uiState.update { it.copy(vaultUnlocked = true, error = null) }
                loadPairingTokens()
            }
            ChatIntent.LockVault -> _uiState.update {
                it.copy(
                    vaultUnlocked = false,
                    vaultPairingTokens = emptyList(),
                    lastGeneratedPairingToken = null
                )
            }
            is ChatIntent.GeneratePairingToken -> generatePairingToken(intent)
            is ChatIntent.RevokePairingToken -> revokePairingToken(intent.tokenId)
            is ChatIntent.UpdatePairingToken -> updatePairingToken(intent)
            is ChatIntent.RegeneratePairingToken -> regeneratePairingToken(intent.tokenId)
            ChatIntent.ClearGeneratedPairingToken -> _uiState.update { it.copy(lastGeneratedPairingToken = null) }
            ChatIntent.CancelStreaming -> cancelStreaming()
            is ChatIntent.SetThoughtDisplayMode -> _uiState.update { it.copy(thoughtDisplayMode = intent.mode) }
        }
    }

    private fun startNewSession(agentId: String) {
        val dao = chatDao ?: return
        if (agentId.isBlank()) {
            _uiState.update { it.copy(error = "Connect an agent before starting a new chat.") }
            return
        }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val sessionId = "session_$now"
            dao.upsertSession(
                AgentSessionEntity(
                    agentId = agentId,
                    sessionId = sessionId,
                    title = "New chat",
                    summary = "",
                    status = "active",
                    createdAt = now,
                    lastActivityAt = now
                )
            )
            switchAgent(agentId, sessionId)
        }
    }

    private fun renameSession(agentId: String, sessionId: String, title: String) {
        val dao = chatDao ?: return
        val cleanTitle = title.trim().take(80)
        if (cleanTitle.isBlank()) return
        viewModelScope.launch { dao.renameSession(agentId, sessionId, cleanTitle) }
    }

    private fun deleteSession(agentId: String, sessionId: String) {
        val dao = chatDao ?: return
        viewModelScope.launch {
            dao.clearMessagesForSession(agentId, sessionId)
            dao.clearThoughtsForSession(agentId, sessionId)
            dao.deleteSession(agentId, sessionId)
            if (dao.getSessionsForAgent(agentId).first().isEmpty()) {
                val now = System.currentTimeMillis()
                val agent = _uiState.value.availableAgents.firstOrNull { it.agentId == agentId }
                dao.upsertSession(
                    AgentSessionEntity(
                        agentId = agentId,
                        sessionId = defaultSessionId(agentId),
                        title = agent?.name ?: "New chat",
                        summary = "",
                        status = "active",
                        createdAt = now,
                        lastActivityAt = now
                    )
                )
            }
        }
    }

    private fun retryFailedMessages() {
        val dao = chatDao ?: return
        viewModelScope.launch {
            val message = dao.getRetryableUserMessages().firstOrNull()
            if (message == null) {
                _uiState.update { it.copy(error = "No failed messages to retry.") }
                return@launch
            }
            retryMessage(message.id)
        }
    }

    private fun applySharedContent(text: String, attachment: InputAttachment?) {
        _uiState.update {
            it.copy(
                pendingShareText = text.takeIf { value -> value.isNotBlank() },
                pendingShareAttachment = attachment,
                error = null
            )
        }
    }

    private fun clearPendingShare() {
        _uiState.update {
            it.copy(pendingShareText = null, pendingShareAttachment = null)
        }
    }

    private fun deleteMessage(messageId: Int) {
        val dao = chatDao ?: return
        if (messageId <= 0) return
        viewModelScope.launch {
            dao.deleteMessage(messageId)
            _uiState.update { it.copy(error = null) }
        }
    }

    private fun retryMessage(messageId: Int) {
        val dao = chatDao ?: return
        viewModelScope.launch {
            val message = dao.getMessageById(messageId)
            val prompt = message?.textContent?.trim().orEmpty()
            if (message == null || message.senderType != "USER" || prompt.isBlank()) {
                _uiState.update { it.copy(error = "Unable to retry this message.") }
                return@launch
            }
            _uiState.update {
                it.copy(activeAgentId = message.agentId, activeSessionId = message.sessionId, error = null)
            }
            startAgentTask(prompt, retryMessageId = message.id)
        }
    }

    private fun startAgentTask(
        prompt: String,
        attachments: List<InputAttachment> = emptyList(),
        retryMessageId: Int? = null
    ) {
        if (!requireConnectedActiveAgent()) return
        streamingJob?.cancel()
        val runId = ++streamingRunId
        streamingJob = viewModelScope.launch {
            val currentAgentId = _uiState.value.activeAgentId
            val currentSessionId = _uiState.value.activeSessionId
            val streamBuffer = StringBuilder()
            var deliveryMessageId: Int? = retryMessageId
            if (chatDao != null) {
                val userMessageTimestamp = System.currentTimeMillis()
                // Clear any thoughts before starting new agent run for this agent
                chatDao.clearThoughtsForSession(currentAgentId, currentSessionId)
                deliveryMessageId = retryMessageId ?: chatDao.insertMessage(
                    ChatMessageEntity(
                        agentId = currentAgentId,
                        sessionId = currentSessionId,
                        senderType = "USER",
                        textContent = prompt,
                        cardId = null,
                        cardSchema = null,
                        timestamp = userMessageTimestamp,
                        deliveryStatus = "sending",
                        clientRequestId = "${currentAgentId}_${currentSessionId}_$userMessageTimestamp"
                    )
                ).toInt()
                if (retryMessageId != null) {
                    chatDao.updateMessageDeliveryStatus(
                        messageId = retryMessageId,
                        status = "sending",
                        timestamp = userMessageTimestamp
                    )
                }
                touchSession(currentAgentId, currentSessionId, prompt, userMessageTimestamp)
                _uiState.update { state ->
                    state.copy(
                        activeThoughts = emptyList(),
                        activeGenerativeUi = null,
                        streamingText = "",
                        streamingState = StreamingState.Loading,
                        isLoading = true,
                        error = null
                    )
                }
            } else {
                // Optimistically update conversation history with user message
                _uiState.update { state ->
                    state.copy(
                        messages = state.messages + ChatMessage.User(prompt),
                        activeThoughts = emptyList(),
                        activeGenerativeUi = null,
                        streamingText = "",
                        streamingState = StreamingState.Loading,
                        isLoading = true,
                        error = null
                    )
                }
            }

            if (attachments.isNotEmpty()) {
                val ocrThoughts = HermesMockOcrThoughts
                val ocrCard = HermesMockOcrSummaryPayload
                if (chatDao != null) {
                    ocrThoughts.forEach { thought ->
                        chatDao.insertThought(
                            ThoughtEntity(
                                agentId = currentAgentId,
                                sessionId = currentSessionId,
                                state = thought.state,
                                activity = thought.activity,
                                thought = thought.thought,
                                connector = thought.connector,
                                timestamp = System.currentTimeMillis()
                            )
                        )
                    }
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "UI",
                            textContent = null,
                            cardId = "mock_receipt_ocr",
                            cardSchema = ocrCard.toString(),
                            timestamp = System.currentTimeMillis()
                        )
                    )
                } else {
                    _uiState.update { state ->
                        state.copy(
                            activeThoughts = state.activeThoughts + ocrThoughts,
                            activeGenerativeUi = ocrCard,
                            messages = state.messages + ChatMessage.GenerativeUiCard(
                                cardId = "mock_receipt_ocr",
                                schema = ocrCard
                            )
                        )
                    }
                }
            }

            try {
                streamProcessor.streamAgentEvents(prompt, currentAgentId, currentSessionId).collect { frame ->
                    when (frame.type) {
                        FrameType.TEXT_FRAME -> {
                            val textPayload = Json.decodeFromJsonElement<TextFramePayload>(frame.payload)
                            if (streamingRunId == runId) {
                                if (streamBuffer.isNotEmpty()) streamBuffer.append(' ')
                                streamBuffer.append(textPayload.text)
                                val nextText = streamBuffer.toString()
                                _uiState.update { state ->
                                    state.copy(
                                        streamingText = nextText,
                                        streamingState = StreamingState.Streaming(nextText),
                                        isLoading = false
                                    )
                                }
                            }
                        }
                        FrameType.THOUGHT_FRAME -> {
                            val thoughtPayload = Json.decodeFromJsonElement<ThoughtFramePayload>(frame.payload)
                            if (chatDao != null) {
                                chatDao.insertThought(
                                    ThoughtEntity(
                                        agentId = currentAgentId,
                                        sessionId = currentSessionId,
                                        state = thoughtPayload.state,
                                        activity = thoughtPayload.activity,
                                        thought = thoughtPayload.thought,
                                        connector = thoughtPayload.connector,
                                        timestamp = System.currentTimeMillis()
                                    )
                                )
                                _uiState.update { state ->
                                    state.copy(isLoading = thoughtPayload.state == "RUNNING")
                                }
                            } else {
                                _uiState.update { state ->
                                    // Maintain list of agent activities in chronological order
                                    val updatedThoughts = state.activeThoughts.filter { it.activity != thoughtPayload.activity } + thoughtPayload
                                    state.copy(
                                        activeThoughts = updatedThoughts,
                                        isLoading = thoughtPayload.state == "RUNNING"
                                    )
                                }
                            }
                        }
                        FrameType.UI_FRAME -> {
                            val uiPayload = Json.decodeFromJsonElement<UiFramePayload>(frame.payload)
                            if (chatDao != null) {
                                chatDao.insertMessage(
                                    ChatMessageEntity(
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
                            // Handled dynamically if agents push direct system actions
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                System.err.println("Error streaming agent events: ${e.message}")
                if (chatDao != null) {
                    deliveryMessageId?.let { messageId ->
                        chatDao.updateMessageDeliveryStatus(
                            messageId = messageId,
                            status = "queued",
                            timestamp = System.currentTimeMillis(),
                            retryIncrement = 1
                        )
                        retryScheduler?.invoke(messageId)
                        val agentName = _uiState.value.availableAgents
                            .firstOrNull { it.agentId == currentAgentId }
                            ?.name
                            ?: currentAgentId
                        deliveryNotifier?.invoke(agentName, prompt, true)
                    }
                }
                if (streamingRunId == runId) {
                    val partialText = streamBuffer.toString().trim()
                    _uiState.update { state ->
                        state.copy(
                            error = "Network stream connection failed: ${e.message}",
                            streamingState = StreamingState.Error(e.message ?: "Stream failed", partialText),
                            streamingText = partialText,
                            isLoading = false
                        )
                    }
                }
                return@launch
            }

            if (streamingRunId != runId) return@launch

            // Flush finished stream text to the timeline cache
            val finalStreamingText = streamBuffer.toString().trim()
            if (chatDao != null) {
                deliveryMessageId?.let { messageId ->
                    chatDao.updateMessageDeliveryStatus(
                        messageId = messageId,
                        status = "sent",
                        timestamp = System.currentTimeMillis()
                    )
                }
                if (finalStreamingText.isNotEmpty()) {
                    val finalMessageTimestamp = System.currentTimeMillis()
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "AGENT",
                            textContent = finalStreamingText,
                            cardId = null,
                            cardSchema = null,
                            timestamp = finalMessageTimestamp
                        )
                    )
                    touchSession(currentAgentId, currentSessionId, finalStreamingText, finalMessageTimestamp)
                }
                _uiState.update { state ->
                    state.copy(
                        streamingText = "",
                        streamingState = StreamingState.Done(finalStreamingText),
                        isLoading = false
                    )
                }
            } else {
                _uiState.update { state ->
                    val finalMessages = if (finalStreamingText.isNotEmpty()) {
                        state.messages + ChatMessage.AgentText(finalStreamingText)
                    } else {
                        state.messages
                    }
                    state.copy(
                        messages = finalMessages,
                        streamingText = "",
                        streamingState = StreamingState.Done(finalStreamingText),
                        isLoading = false
                    )
                }
            }
        }
    }

    private fun cancelStreaming() {
        streamingJob?.cancel()
        streamingRunId++
        _uiState.update { state ->
            state.copy(
                streamingText = "",
                streamingState = StreamingState.Idle,
                isLoading = false
            )
        }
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
        _uiState.update { it.copy(pendingActionApproval = null) }
        dispatchAction(
            action = pending.action,
            payload = pending.payload,
            targetAgentId = pending.agentId,
            targetSessionId = pending.sessionId
        )
    }

    private fun rejectPendingAction() {
        val pending = _uiState.value.pendingActionApproval ?: return
        _uiState.update { it.copy(pendingActionApproval = null, error = null) }
        viewModelScope.launch {
            val text = "Rejected action: ${pending.action}"
            if (chatDao != null) {
                val timestamp = System.currentTimeMillis()
                chatDao.insertMessage(
                    ChatMessageEntity(
                        agentId = pending.agentId,
                        sessionId = pending.sessionId,
                        senderType = "COMMAND",
                        textContent = text,
                        cardId = null,
                        cardSchema = null,
                        timestamp = timestamp
                    )
                )
                touchSession(pending.agentId, pending.sessionId, text, timestamp)
            } else {
                _uiState.update { state -> state.copy(messages = state.messages + ChatMessage.Command(text)) }
            }
        }
    }

    private fun dispatchAction(
        action: String,
        payload: Map<String, String>,
        targetAgentId: String? = null,
        targetSessionId: String? = null
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val currentAgentId = targetAgentId ?: _uiState.value.activeAgentId
            val currentSessionId = targetSessionId ?: _uiState.value.activeSessionId
            try {
                // Call Ktor Client REST endpoint to process interactive widget button clicks
                val resultText = streamProcessor.sendUiAction(currentAgentId, currentSessionId, action, payload)
                
                // Mocks receiving booking confirmation details back and updating state
                if (chatDao != null) {
                    val actionTimestamp = System.currentTimeMillis()
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "AGENT",
                            textContent = resultText,
                            cardId = null,
                            cardSchema = null,
                            timestamp = actionTimestamp
                        )
                    )
                    touchSession(currentAgentId, currentSessionId, resultText, actionTimestamp)
                    _uiState.update { it.copy(isLoading = false) }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            messages = state.messages + ChatMessage.AgentText(resultText)
                        )
                    }
                }
            } catch (e: Exception) {
                val fallbackText = "Action '$action' queued in local mock mode. Gateway unavailable: ${e.message}"
                if (chatDao != null) {
                    val fallbackTimestamp = System.currentTimeMillis()
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "AGENT",
                            textContent = fallbackText,
                            cardId = null,
                            cardSchema = null,
                            timestamp = fallbackTimestamp
                        )
                    )
                    touchSession(currentAgentId, currentSessionId, fallbackText, fallbackTimestamp)
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            error = "Gateway action fallback used: ${e.message}"
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            error = "Gateway action fallback used: ${e.message}",
                            messages = state.messages + ChatMessage.AgentText(fallbackText)
                        )
                    }
                }
            }
        }
    }

    private fun setSessionPinned(agentId: String, sessionId: String, pinned: Boolean) {
        val dao = chatDao ?: return
        viewModelScope.launch {
            dao.setSessionPinned(agentId, sessionId, pinned)
            _uiState.update { it.copy(error = null) }
        }
    }

    private fun setSessionArchived(agentId: String, sessionId: String, archived: Boolean) {
        val dao = chatDao ?: return
        viewModelScope.launch {
            dao.setSessionArchived(agentId, sessionId, archived)
            if (archived &&
                _uiState.value.activeAgentId == agentId &&
                _uiState.value.activeSessionId == sessionId
            ) {
                val fallbackSession = dao.getSessionsForAgent(agentId).first()
                    .firstOrNull { !it.archived && it.sessionId != sessionId }
                if (fallbackSession != null) {
                    switchAgent(agentId, fallbackSession.sessionId)
                }
            }
            _uiState.update { it.copy(error = null) }
        }
    }

    private fun executeSlashCommand(
        rawText: String,
        command: InputCommandChip,
        args: Map<String, String> = emptyMap()
    ) {
        if (!requireConnectedActiveAgent()) return
        streamingJob?.cancel()
        val runId = ++streamingRunId
        streamingJob = viewModelScope.launch {
            val currentAgentId = _uiState.value.activeAgentId
            val currentSessionId = _uiState.value.activeSessionId
            val commandName = command.slashName ?: command.id.removePrefix("slash_")
            val canonicalCommand = "/$commandName"
            val displayText = if (rawText.trim().substringBefore(" ") == canonicalCommand) {
                rawText.ifBlank { canonicalCommand }
            } else {
                canonicalCommand
            }
            _uiState.update {
                it.copy(
                    isLoading = true,
                    error = null,
                    streamingState = StreamingState.Loading,
                    streamingText = ""
                )
            }

            if (chatDao != null) {
                val timestamp = System.currentTimeMillis()
                chatDao.insertMessage(
                    ChatMessageEntity(
                        agentId = currentAgentId,
                        sessionId = currentSessionId,
                        senderType = "COMMAND",
                        textContent = displayText,
                        cardId = null,
                        cardSchema = null,
                        timestamp = timestamp
                    )
                )
                touchSession(currentAgentId, currentSessionId, displayText, timestamp)
            } else {
                _uiState.update { state ->
                    state.copy(messages = state.messages + ChatMessage.Command(displayText))
                }
            }

            try {
                val resultText = streamProcessor.executeSlashCommand(
                    agentId = currentAgentId,
                    sessionId = currentSessionId,
                    command = commandName,
                    rawText = displayText,
                    args = args
                )
                if (streamingRunId != runId) return@launch
                if (chatDao != null) {
                    val timestamp = System.currentTimeMillis()
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "AGENT",
                            textContent = resultText,
                            cardId = null,
                            cardSchema = null,
                            timestamp = timestamp
                        )
                    )
                    touchSession(currentAgentId, currentSessionId, resultText, timestamp)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            streamingText = "",
                            streamingState = StreamingState.Done(resultText)
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages + ChatMessage.AgentText(resultText),
                            isLoading = false,
                            streamingText = "",
                            streamingState = StreamingState.Done(resultText)
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (streamingRunId != runId) return@launch
                val fallbackText = localSlashCommandFallback(command, currentAgentId)
                if (chatDao != null) {
                    val timestamp = System.currentTimeMillis()
                    chatDao.insertMessage(
                        ChatMessageEntity(
                            agentId = currentAgentId,
                            sessionId = currentSessionId,
                            senderType = "AGENT",
                            textContent = fallbackText,
                            cardId = null,
                            cardSchema = null,
                            timestamp = timestamp
                        )
                    )
                    touchSession(currentAgentId, currentSessionId, fallbackText, timestamp)
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            streamingText = "",
                            streamingState = StreamingState.Done(fallbackText),
                            error = null
                        )
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(
                            messages = state.messages + ChatMessage.AgentText(fallbackText),
                            isLoading = false,
                            streamingText = "",
                            streamingState = StreamingState.Done(fallbackText),
                            error = null
                        )
                    }
                }
            }
        }
    }

    private fun requireConnectedActiveAgent(): Boolean {
        val state = _uiState.value
        if (state.availableAgents.any { it.agentId == state.activeAgentId }) return true
        if (chatDao == null) return true
        _uiState.update { it.copy(error = "Connect an agent before sending a message.") }
        return false
    }

    private fun localSlashCommandFallback(command: InputCommandChip, agentId: String): String {
        val agentName = _uiState.value.availableAgents.firstOrNull { it.agentId == agentId }?.name
            ?: agentId.replaceFirstChar { it.uppercase() }
        val slashName = command.slashName ?: command.id.removePrefix("slash_")
        if (slashName == "help") {
            return "$agentName commands:\n" + _uiState.value.activeAgentCommands
                .filter { it.slashName != null }
                .joinToString("\n") { item ->
                    "${item.label} - ${item.description.ifBlank { "Run ${item.label}" }}"
                }
        }
        return "$agentName queued ${command.label}. Gateway execution is unavailable, so this command was handled locally."
    }

    private fun loadPairingTokens() {
        viewModelScope.launch {
            runCatching { streamProcessor.listPairingTokens() }
                .onSuccess { tokens ->
                    _uiState.update { state ->
                        state.copy(
                            vaultPairingTokens = tokens.map { token ->
                                VaultPairingTokenUi(
                                    tokenId = token.tokenId,
                                    label = token.label,
                                    token = token.secret,
                                    agentType = token.agentType,
                                    capabilities = token.capabilities,
                                    createdAt = token.createdAt,
                                    claimedAt = token.claimedAt,
                                    revokedAt = token.revokedAt
                                )
                            }
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { state ->
                        state.copy(error = "Unable to load pairing keys: ${error.message}")
                    }
                }
        }
    }

    private suspend fun touchSession(
        agentId: String,
        sessionId: String,
        summary: String,
        timestamp: Long
    ) {
        chatDao?.updateSessionSummary(
            agentId = agentId,
            sessionId = sessionId,
            summary = summary,
            lastActivityAt = timestamp
        )
    }

    private suspend fun ensureSessionExists(agentId: String) {
        val dao = chatDao ?: return
        if (dao.getSessionsForAgent(agentId).first().isNotEmpty()) return

        val now = System.currentTimeMillis()
        val agent = _uiState.value.availableAgents.firstOrNull { it.agentId == agentId }
        dao.upsertSession(
            AgentSessionEntity(
                agentId = agentId,
                sessionId = defaultSessionId(agentId),
                title = agent?.name ?: agentId,
                summary = agent?.description.orEmpty(),
                status = "active",
                createdAt = now,
                lastActivityAt = now
            )
        )
    }

    private fun generatePairingToken(intent: ChatIntent.GeneratePairingToken) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val token = streamProcessor.createPairingToken(
                    intent.label,
                    intent.agentType,
                    intent.capabilities
                )
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        lastGeneratedPairingToken = token.secret,
                        vaultPairingTokens = state.vaultPairingTokens + VaultPairingTokenUi(
                            tokenId = token.tokenId,
                            label = token.label,
                            token = token.secret,
                            agentType = token.agentType,
                            capabilities = token.capabilities,
                            createdAt = token.createdAt,
                            claimedAt = token.claimedAt,
                            revokedAt = token.revokedAt
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        error = "Unable to generate pairing key: ${e.message}"
                    )
                }
            }
        }
    }

    private fun revokePairingToken(tokenId: String) {
        viewModelScope.launch {
            runCatching { streamProcessor.revokePairingToken(tokenId) }
            _uiState.update { state ->
                state.copy(vaultPairingTokens = state.vaultPairingTokens.filterNot { it.tokenId == tokenId })
            }
        }
    }

    private fun updatePairingToken(intent: ChatIntent.UpdatePairingToken) {
        viewModelScope.launch {
            runCatching {
                streamProcessor.updatePairingToken(
                    tokenId = intent.tokenId,
                    label = intent.label,
                    agentType = intent.agentType,
                    capabilities = intent.capabilities
                )
            }.onSuccess { token ->
                _uiState.update { state ->
                    state.copy(
                        vaultPairingTokens = state.vaultPairingTokens.map {
                            if (it.tokenId == token.tokenId) {
                                VaultPairingTokenUi(
                                    tokenId = token.tokenId,
                                    label = token.label,
                                    token = token.secret,
                                    agentType = token.agentType,
                                    capabilities = token.capabilities,
                                    createdAt = token.createdAt,
                                    claimedAt = token.claimedAt,
                                    revokedAt = token.revokedAt
                                )
                            } else {
                                it
                            }
                        },
                        error = null
                    )
                }
            }.onFailure { error ->
                _uiState.update { it.copy(error = "Unable to update pairing key: ${error.message}") }
            }
        }
    }

    private fun regeneratePairingToken(tokenId: String) {
        viewModelScope.launch {
            runCatching { streamProcessor.regeneratePairingToken(tokenId) }
                .onSuccess { token ->
                    _uiState.update { state ->
                        state.copy(
                            lastGeneratedPairingToken = token.secret,
                            vaultPairingTokens = state.vaultPairingTokens.map {
                                if (it.tokenId == token.tokenId) {
                                    VaultPairingTokenUi(
                                        tokenId = token.tokenId,
                                        label = token.label,
                                        token = token.secret,
                                        agentType = token.agentType,
                                        capabilities = token.capabilities,
                                        createdAt = token.createdAt,
                                        claimedAt = token.claimedAt,
                                        revokedAt = token.revokedAt
                                    )
                                } else {
                                    it
                                }
                            },
                            error = null
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update { it.copy(error = "Unable to regenerate pairing key: ${error.message}") }
                }
        }
    }

    companion object {
        private val Json = kotlinx.serialization.json.Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        private val defaultDevAgents = listOf(
            ConnectedAgentDto(
                agentId = "hermes",
                name = "Hermes",
                description = "Connected self-learning agent",
                endpoint = "http://10.0.2.2:3000/api/mock-agents/hermes",
                type = "hermes",
                capabilities = listOf("chat", "thoughts", "tools", "commands")
            ),
            ConnectedAgentDto(
                agentId = "openclaw",
                name = "OpenClaw",
                description = "Connected systems and operations agent",
                endpoint = "http://10.0.2.2:3000/api/mock-agents/openclaw",
                type = "openclaw",
                capabilities = listOf("chat", "thoughts", "systems")
            ),
            ConnectedAgentDto(
                agentId = "aether",
                name = "Aether",
                description = "Connected budget and analytics agent",
                endpoint = "http://10.0.2.2:3000/api/mock-agents/aether",
                type = "aether",
                capabilities = listOf("chat", "thoughts", "analytics", "genui")
            )
        )
    }
}

private fun ConnectedAgentDto.toAgentEntity(): AgentEntity = AgentEntity(
    agentId = agentId,
    name = name,
    avatarUrl = avatarUrl,
    description = description,
    endpoint = endpoint,
    agentType = type,
    status = status,
    capabilities = capabilities.joinToString(","),
    validatedAt = System.currentTimeMillis()
)

private fun List<AgentCommandDto>.toInputCommandChips(): List<InputCommandChip> =
    map { command ->
        InputCommandChip(
            id = "slash_${command.name}",
            label = "/${command.name}",
            prompt = "/${command.name}",
            description = command.description,
            slashName = command.name,
            args = command.args.map { arg ->
                CommandArgSpec(
                    name = arg.name,
                    description = arg.description,
                    type = arg.type,
                    required = arg.required
                )
            }
        )
    }

private fun defaultSessionId(agentId: String): String = "default"
