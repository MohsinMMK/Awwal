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

data class SessionState(
    val activeSessionId: String = "default",
    val inboxSummaries: List<AgentInboxSummary> = emptyList(),
    val availableSessions: List<AgentSessionEntity> = emptyList(),
    val inboxSearchQuery: String = "",
    val inboxFilter: com.universal.messenger.model.InboxFilter = com.universal.messenger.model.InboxFilter.All
)

data class AgentState(
    val activeAgentId: String = "hermes",
    val availableAgents: List<AgentEntity> = emptyList(),
    val activeAgentCommands: List<InputCommandChip> = emptyList(),
    val activeAgentRuntimeCapabilities: AgentRuntimeCapabilities = AgentRuntimeCapabilities(),
    val setupHermesReady: Boolean = false,
    val setupDiscover: SetupDiscoverResponse? = null,
    val setupDiscoverError: String? = null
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
    val devicesError: String? = null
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
    val composerDrafts: Map<String, String> = emptyMap(),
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
    val liveStreamConnection: com.universal.messenger.model.LiveStreamConnectionUi? = null
) {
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
            inboxFilter = inboxFilter
        )

    val agentState: AgentState
        get() = AgentState(
            activeAgentId = activeAgentId,
            availableAgents = availableAgents,
            activeAgentCommands = activeAgentCommands,
            activeAgentRuntimeCapabilities = activeAgentRuntimeCapabilities,
            setupHermesReady = setupHermesReady,
            setupDiscover = setupDiscover,
            setupDiscoverError = setupDiscoverError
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
            devicesError = devicesError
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
        override val timestamp: Long = System.currentTimeMillis()
    ) : ChatMessage
    data class GenerativeUiCard(
        val cardId: String,
        val schema: JsonObject,
        override val timestamp: Long = System.currentTimeMillis()
    ) : ChatMessage
}
