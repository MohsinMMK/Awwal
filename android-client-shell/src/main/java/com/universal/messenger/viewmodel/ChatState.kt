package com.universal.messenger.viewmodel

import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.model.AgentRuntimeCapabilities
import com.universal.messenger.model.CommandCompletionUi
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.network.AuditEventDto
import com.universal.messenger.network.DeviceSummaryDto
import com.universal.messenger.network.SetupDiscoverResponse
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.Serializable

@Serializable
data class PendingActionApproval(
    val action: String,
    val payload: Map<String, String>,
    val agentId: String,
    val sessionId: String,
    val requestedAt: Long,
    val title: String = "Approve action?",
    val description: String = "Agent requests permission before running this action.",
    val rejectPayload: Map<String, String> = payload
)

data class ChatStreamState(
    val messages: List<ChatMessage> = emptyList(),
    val runActivity: RunActivityUiState? = null,
    val activeGenerativeUi: JsonObject? = null,
    val streamingText: String = "",
    val streamingState: StreamingState = StreamingState.Idle,
    val isLoading: Boolean = false,
    val error: String? = null,
    val pendingActionApproval: PendingActionApproval? = null,
    val pendingShareText: String? = null,
    val pendingShareAttachment: InputAttachment? = null,
    val composerDrafts: Map<String, String> = emptyMap(),
    val activeRunId: String? = null
)

/**
 * T5-F2: state of a user-triggered refresh (pull to refresh or the Refresh button).
 * [errorSerial] increments per failure so the UI shows each failure exactly once.
 */
data class RefreshUiState(
    val refreshing: Boolean = false,
    val error: String? = null,
    val errorSerial: Int = 0,
    val lastSucceededAt: Long? = null
)

/** T5-F3: one command row in the agent details sheet. */
data class AgentCommandUi(
    val name: String,
    val description: String,
    val category: String,
    val risk: String,
    val aliases: List<String> = emptyList()
)

/** T5-F3: command catalog state for the details sheet. */
sealed interface LoadState {
    data object Loading : LoadState
    data object Loaded : LoadState
    /** `501 COMMANDS_UNSUPPORTED`. */
    data object Unsupported : LoadState
    /** `502 COMMAND_CATALOG_UNAVAILABLE` and any other failure. */
    data class Unavailable(val message: String) : LoadState
    /** `404`. */
    data object NotFound : LoadState
}

/** T5-F3: details sheet data that is not already on [ChatUiState.availableAgents]. */
data class AgentDetailsUiState(
    val agentId: String,
    val commands: List<AgentCommandUi> = emptyList(),
    val commandsState: LoadState = LoadState.Loading
)

/** T5-F3: progress of `DELETE /api/agents/:id` (operator credential only). */
data class AgentRemovalUiState(
    val agentId: String,
    val agentName: String = "",
    val inProgress: Boolean = false,
    val error: String? = null,
    /**
     * Increments once per successful removal so the UI shows one "removed" snackbar. It comes from
     * a ViewModel-lifetime counter that a gateway switch never resets, so it only ever grows.
     */
    val completedSerial: Int = 0
)

/**
 * T5-F5: in-memory system status (never persisted). [failureSerial] increments per failure so the
 * UI shows each failure once; [retryNotBefore] (epoch millis) blocks retries until a 429/503
 * `Retry-After` elapses.
 */
data class SystemStatusUiState(
    val status: com.universal.messenger.network.SystemStatusDto? = null,
    val loading: Boolean = false,
    val failure: com.universal.messenger.network.SystemStatusFailure? = null,
    val failureSerial: Int = 0,
    val fetchedAt: Long? = null,
    val retryNotBefore: Long? = null,
    /**
     * Changes on every gateway credential install (also a re-pair of the same URL), which resets
     * this state; the screen keys its automatic load on it.
     */
    val gatewayRevision: Long = 0L
)

data class SessionState(
    val activeSessionId: String = "default",
    val inboxSummaries: List<AgentInboxSummary> = emptyList(),
    val availableSessions: List<AgentSessionEntity> = emptyList(),
    val inboxSearchQuery: String = "",
    val inboxFilter: com.universal.messenger.model.InboxFilter = com.universal.messenger.model.InboxFilter.All,
    val inboxRefresh: RefreshUiState = RefreshUiState()
)

data class AgentState(
    val activeAgentId: String = "hermes",
    val availableAgents: List<AgentEntity> = emptyList(),
    val activeAgentCommands: List<InputCommandChip> = emptyList(),
    val activeAgentRuntimeCapabilities: AgentRuntimeCapabilities = AgentRuntimeCapabilities(),
    val setupHermesReady: Boolean = false,
    val setupDiscover: SetupDiscoverResponse? = null,
    val setupDiscoverError: String? = null,
    val agentsRefresh: RefreshUiState = RefreshUiState(),
    val agentAliases: Map<String, String> = emptyMap(),
    val defaultAgentId: String? = null,
    val agentDetails: AgentDetailsUiState? = null,
    val agentRemoval: AgentRemovalUiState? = null
)

data class VaultState(
    val vaultUnlocked: Boolean = false,
    val vaultPairingTokens: List<VaultPairingTokenUi> = emptyList(),
    val lastGeneratedPairingToken: String? = null
)

data class GatewayState(
    val gatewayBaseUrl: String = "",
    val defaultGatewayBaseUrl: String = "",
    val gatewayApiKey: String = "",
    val defaultGatewayApiKey: String = "",
    val gatewayUsesDeviceCredential: Boolean = false,
    val currentGatewayDeviceId: String? = null,
    val gatewayConnectionStatus: GatewayConnectionStatus = GatewayConnectionStatus.Unknown,
    val showOnboarding: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val pendingConnectionLink: String? = null,
    val setupEntryStep: Int = 0,
    val auditEvents: List<AuditEventDto> = emptyList(),
    val auditLogLoading: Boolean = false,
    val auditLogError: String? = null,
    val devices: List<DeviceSummaryDto> = emptyList(),
    val devicesLoading: Boolean = false,
    val devicesError: String? = null,
    val systemStatus: SystemStatusUiState = SystemStatusUiState()
)

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val runActivity: RunActivityUiState? = null,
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
    val activeAgentCommands: List<InputCommandChip> = emptyList(),
    val commandCompletions: List<CommandCompletionUi> = emptyList(),
    val commandCompletionReplaceFrom: Int = 0,
    val showSessionPicker: Boolean = false,
    val activeAgentRuntimeCapabilities: AgentRuntimeCapabilities = AgentRuntimeCapabilities(),
    val gatewayBaseUrl: String = "",
    val defaultGatewayBaseUrl: String = "",
    val gatewayApiKey: String = "",
    val defaultGatewayApiKey: String = "",
    val gatewayUsesDeviceCredential: Boolean = false,
    val currentGatewayDeviceId: String? = null,
    val gatewayConnectionStatus: GatewayConnectionStatus = GatewayConnectionStatus.Unknown,
    val showOnboarding: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val pendingConnectionLink: String? = null,
    val setupEntryStep: Int = 0,
    val setupHermesReady: Boolean = false,
    val setupDiscover: SetupDiscoverResponse? = null,
    val setupDiscoverError: String? = null,
    val pendingActionApproval: PendingActionApproval? = null,
    val auditEvents: List<AuditEventDto> = emptyList(),
    val auditLogLoading: Boolean = false,
    val auditLogError: String? = null,
    val devices: List<DeviceSummaryDto> = emptyList(),
    val devicesLoading: Boolean = false,
    val devicesError: String? = null,
    val pendingShareText: String? = null,
    val pendingShareAttachment: InputAttachment? = null,
    /** T4-F2: Direct Share destination for the pending share; null opens a new Hermes chat. */
    val pendingShareTarget: ShareTarget? = null,
    val composerDrafts: Map<String, String> = emptyMap(),
    /**
     * T2-F3: false until the persisted drafts were read once from DataStore. The composer ignores
     * inbound draft values until then, and draft persistence waits for it, so a restored buffer or
     * an early save never overwrites drafts that have not loaded yet.
     */
    val composerDraftsLoaded: Boolean = true,
    val initialContentLoaded: Boolean = false,
    val inboxSearchQuery: String = "",
    val activeRunId: String? = null,
    val inboxFilter: com.universal.messenger.model.InboxFilter = com.universal.messenger.model.InboxFilter.All,
    /** T6-F2: active server-requested send cooldown; null when sending is allowed. */
    val sendCooldown: com.universal.messenger.model.SendCooldownUi? = null,
    /** T6-F3: connection banner for Home and Chat. */
    val connectionBanner: com.universal.messenger.model.ConnectionBannerUi =
        com.universal.messenger.model.ConnectionBannerUi.Hidden,
    /** T6-F1: transient live-stream reconnect state; null when connected normally. */
    val liveStreamConnection: com.universal.messenger.model.LiveStreamConnectionUi? = null,
    /** T3-F2: active "edit last message" session; null when the composer is in normal mode. */
    val editingMessage: MessageEditSession? = null,
    /** T5-F2: Home pull to refresh (agents + Hermes stored sessions). */
    val inboxRefresh: RefreshUiState = RefreshUiState(),
    /** T5-F2: Agents pull to refresh and per-agent health refresh. */
    val agentsRefresh: RefreshUiState = RefreshUiState(),
    /** T5-F3: agentId → local alias for the current gateway configuration. */
    val agentAliases: Map<String, String> = emptyMap(),
    /** T5-F3: default agent for the current gateway configuration. */
    val defaultAgentId: String? = null,
    /** T5-F3: open agent details sheet data. */
    val agentDetails: AgentDetailsUiState? = null,
    /** T5-F3: agent removal progress. */
    val agentRemoval: AgentRemovalUiState? = null,
    /** T5-F5: Settings > Advanced > System status. */
    val systemStatus: SystemStatusUiState = SystemStatusUiState()
) {
    /** T3-F2: which last-turn edit actions are available right now (derived, see [computeLastTurnEdit]). */
    val lastTurnEdit: LastTurnEditState?
        get() = computeLastTurnEdit(this)

    val chatStreamState: ChatStreamState
        get() = ChatStreamState(
            messages = messages,
            runActivity = runActivity,
            activeGenerativeUi = activeGenerativeUi,
            streamingText = streamingText,
            streamingState = streamingState,
            isLoading = isLoading,
            error = error,
            pendingActionApproval = pendingActionApproval,
            pendingShareText = pendingShareText,
            pendingShareAttachment = pendingShareAttachment,
            composerDrafts = composerDrafts,
            activeRunId = activeRunId
        )

    val sessionState: SessionState
        get() = SessionState(
            activeSessionId = activeSessionId,
            inboxSummaries = inboxSummaries,
            availableSessions = availableSessions,
            inboxSearchQuery = inboxSearchQuery,
            inboxFilter = inboxFilter,
            inboxRefresh = inboxRefresh
        )

    val agentState: AgentState
        get() = AgentState(
            activeAgentId = activeAgentId,
            availableAgents = availableAgents,
            activeAgentCommands = activeAgentCommands,
            activeAgentRuntimeCapabilities = activeAgentRuntimeCapabilities,
            setupHermesReady = setupHermesReady,
            setupDiscover = setupDiscover,
            setupDiscoverError = setupDiscoverError,
            agentsRefresh = agentsRefresh,
            agentAliases = agentAliases,
            defaultAgentId = defaultAgentId,
            agentDetails = agentDetails,
            agentRemoval = agentRemoval
        )

    val vaultState: VaultState
        get() = VaultState(
            vaultUnlocked = vaultUnlocked,
            vaultPairingTokens = vaultPairingTokens,
            lastGeneratedPairingToken = lastGeneratedPairingToken
        )

    val gatewayState: GatewayState
        get() = GatewayState(
            gatewayBaseUrl = gatewayBaseUrl,
            defaultGatewayBaseUrl = defaultGatewayBaseUrl,
            gatewayApiKey = gatewayApiKey,
            defaultGatewayApiKey = defaultGatewayApiKey,
            gatewayUsesDeviceCredential = gatewayUsesDeviceCredential,
            currentGatewayDeviceId = currentGatewayDeviceId,
            gatewayConnectionStatus = gatewayConnectionStatus,
            showOnboarding = showOnboarding,
            onboardingCompleted = onboardingCompleted,
            pendingConnectionLink = pendingConnectionLink,
            setupEntryStep = setupEntryStep,
            auditEvents = auditEvents,
            auditLogLoading = auditLogLoading,
            auditLogError = auditLogError,
            devices = devices,
            devicesLoading = devicesLoading,
            devicesError = devicesError,
            systemStatus = systemStatus
        )
}

enum class GatewayConnectionStatus {
    Unknown,
    Checking,
    Online,
    NeedsReconnect,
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

sealed interface ChatMessage {
    val timestamp: Long

    data class User(
        val text: String,
        val messageId: Int = 0,
        val deliveryStatus: String = "sent",
        val retryCount: Int = 0,
        override val timestamp: Long = System.currentTimeMillis()
    ) : ChatMessage
    data class Command(
        val text: String,
        override val timestamp: Long = System.currentTimeMillis()
    ) : ChatMessage
    data class AgentText(
        val text: String,
        override val timestamp: Long = System.currentTimeMillis(),
        /** Room row id (T3-F2); 0 for transient, not-yet-persisted text. */
        val messageId: Int = 0
    ) : ChatMessage
    data class GenerativeUiCard(
        val cardId: String,
        val schema: JsonObject,
        override val timestamp: Long = System.currentTimeMillis()
    ) : ChatMessage
}

/** T3-F2: how an edit of the last user message is applied. */
enum class MessageEditMode {
    /** Native Hermes session: rewind the last turn in Hermes, then send the edited text. */
    Rewind,
    /** The newest user row is failed/queued: update it locally and retry. */
    LocalUndelivered,
    /** Any other agent/session: copy the text into the composer and send it as a new message. */
    CopyToComposer
}

data class LastTurnEditState(
    val userMessageId: Int,
    val agentMessageId: Int?,
    val mode: MessageEditMode
)

data class MessageEditSession(
    val messageId: Int,
    val originalText: String,
    val mode: MessageEditMode,
    val previousDraft: String,
    val isSubmitting: Boolean = false
)

/**
 * T3-F2 eligibility. Only the newest user row is editable, and nothing is offered while a run is
 * streaming/loading, an edit is submitting, or the gateway needs reconnecting:
 * - failed/queued → [MessageEditMode.LocalUndelivered] (any agent);
 * - sent, agent has `rewind`, session is native (`isRemote`) → [MessageEditMode.Rewind] plus Regenerate on
 *   the newest persisted agent reply after it;
 * - sent otherwise → [MessageEditMode.CopyToComposer].
 */
internal fun computeLastTurnEdit(state: ChatUiState): LastTurnEditState? {
    // A Rewind edit in flight counts as busy too, so Regenerate/Edit cannot start a second rewind.
    val busy = state.isLoading ||
        state.editingMessage?.isSubmitting == true ||
        state.streamingState is com.universal.messenger.model.StreamingState.Loading ||
        state.streamingState is com.universal.messenger.model.StreamingState.Streaming
    if (busy) return null
    val userIndex = state.messages.indexOfLast { it is ChatMessage.User && it.messageId > 0 }
    if (userIndex < 0) return null
    val user = state.messages[userIndex] as ChatMessage.User
    return when (user.deliveryStatus) {
        "failed", "queued" -> LastTurnEditState(user.messageId, null, MessageEditMode.LocalUndelivered)
        "sent" -> {
            val gatewayUsable = state.gatewayConnectionStatus != GatewayConnectionStatus.NeedsReconnect &&
                state.gatewayConnectionStatus != GatewayConnectionStatus.Offline
            val agent = state.availableAgents.firstOrNull { it.agentId == state.activeAgentId }
            val session = state.availableSessions.firstOrNull {
                it.agentId == state.activeAgentId && it.sessionId == state.activeSessionId
            }
            val canRewind = gatewayUsable &&
                agent != null &&
                agent.toRuntimeCapabilities().rewind &&
                session?.isRemote == true
            if (canRewind) {
                // Regenerate is a rewind plus an immediate send, so it is hidden while a T6-F2 send cooldown runs
                // (the composer's send is disabled too). Edit stays: the ViewModel refuses its submit before the
                // rewind and keeps the text in the composer.
                val agentReply = if (state.sendCooldown != null) {
                    null
                } else {
                    state.messages.drop(userIndex + 1)
                        .lastOrNull { it is ChatMessage.AgentText && it.messageId > 0 } as? ChatMessage.AgentText
                }
                LastTurnEditState(user.messageId, agentReply?.messageId, MessageEditMode.Rewind)
            } else {
                LastTurnEditState(user.messageId, null, MessageEditMode.CopyToComposer)
            }
        }
        else -> null
    }
}
