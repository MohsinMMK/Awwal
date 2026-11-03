package com.universal.messenger.viewmodel

import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip

sealed interface ChatIntent {
    sealed interface Stream : ChatIntent
    sealed interface Session : ChatIntent
    sealed interface Agent : ChatIntent
    sealed interface Gateway : ChatIntent
    sealed interface Vault : ChatIntent

    data class SendMessage(val prompt: String, val attachments: List<InputAttachment> = emptyList()) : Stream
    data class ExecuteSlashCommand(
        val rawText: String,
        val command: InputCommandChip,
        val args: Map<String, String> = emptyMap()
    ) : Stream
    data class RequestActionApproval(val action: String, val payload: Map<String, String>) : Stream
    data class ExecuteUiAction(val action: String, val payload: Map<String, String>) : Stream
    data object ApprovePendingAction : Stream
    data object RejectPendingAction : Stream
    data class RetryMessage(val messageId: Int) : Stream
    data class RetryRun(val messageId: Int) : Stream
    data class CheckRun(val messageId: Int) : Stream
    data object RetryFailedMessages : Stream
    data class DeleteMessage(val messageId: Int) : Stream
    data class ApplySharedContent(
        val text: String = "",
        val attachment: InputAttachment? = null,
        /** T4-F2 Direct Share: the Hermes conversation chosen in the Sharesheet; null = new chat. */
        val target: ShareTarget? = null
    ) : Stream
    data object ClearPendingShare : Stream
    data class UpdateComposerDraft(
        val agentId: String,
        val sessionId: String,
        val text: String
    ) : Stream
    data object CancelStreaming : Stream
    data class ShowInlineMessage(val message: String) : Stream
    /** T3-F2: start editing the last user message (composer filled, banner shown). */
    data class BeginEditMessage(val messageId: Int) : Stream
    data object CancelEditMessage : Stream
    /** T3-F2: the UI sends this only after confirmation in Rewind mode. */
    data class SubmitEditedMessage(val text: String) : Stream
    /**
     * T3-F2: the UI sends this only after confirmation, with the turn the user confirmed. [agentMessageId] is the
     * reply that was on screen; the ViewModel refuses if the latest turn is no longer that pair.
     */
    data class RegenerateResponse(val userMessageId: Int, val agentMessageId: Int?) : Stream

    data class OpenChat(val agentId: String, val sessionId: String? = null) : Session
    data class StartNewSession(val agentId: String) : Session
    data class RenameSession(val agentId: String, val sessionId: String, val title: String) : Session
    data class DeleteSession(val agentId: String, val sessionId: String) : Session
    data class SetInboxSearchQuery(val query: String) : Session
    data class SetInboxFilter(val filter: com.universal.messenger.model.InboxFilter) : Session
    data class SetSessionPinned(val agentId: String, val sessionId: String, val pinned: Boolean) : Session
    data class SetSessionArchived(val agentId: String, val sessionId: String, val archived: Boolean) : Session
    data object OpenSessionPicker : Session
    data object DismissSessionPicker : Session
    /** T5-F2: pull to refresh / Refresh button on Home (agents, then Hermes stored sessions). */
    data object RefreshInbox : Session
    /**
     * T4-F1: the conversation on screen (null = none, e.g. app paused or not in Chat). Marks it
     * read and suppresses its notifications.
     */
    data class ConversationVisibilityChanged(val agentId: String?, val sessionId: String?) : Session

    data class SwitchAgent(val agentId: String) : Agent
    data class RegisterAgent(val name: String, val endpoint: String, val description: String) : Agent
    data class RefreshAgentHealth(val agentId: String) : Agent
    data class RemoveAgent(val agentId: String) : Agent
    data object OpenAgents : Agent
    data object ConnectHermesOneTap : Agent
    /** T5-F2: pull to refresh / Refresh button on Agents. */
    data object RefreshAgents : Agent
    /** T5-F3: phone-local display name; null or blank clears it. Never sent to the gateway. */
    data class SetAgentAlias(val agentId: String, val alias: String?) : Agent
    /** T5-F3: agent that opens first; null clears it. */
    data class SetDefaultAgent(val agentId: String?) : Agent
    /** T5-F3: loads the details sheet's command catalog (does not touch the composer commands). */
    data class LoadAgentDetails(val agentId: String) : Agent
    data object DismissAgentDetails : Agent

    data class UpdateGatewayBaseUrl(val baseUrl: String) : Gateway
    data class UpdateGatewayApiKey(val apiKey: String) : Gateway
    data class UpdateGatewayCredentials(val baseUrl: String, val apiKey: String) : Gateway
    data object ResetGatewayBaseUrl : Gateway
    data object ResetGatewayApiKey : Gateway
    data object RefreshGatewayConnectionStatus : Gateway
    data object RefreshAuditEvents : Gateway
    data object RefreshDevices : Gateway
    data class RevokeDevice(val deviceId: String) : Gateway
    data class ApplyConnectionBundle(
        val gatewayUrl: String,
        val gatewayApiKey: String,
        val agentId: String = "hermes"
    ) : Gateway
    data class ApplyConnectionLink(val rawLink: String) : Gateway
    data class StageConnectionLink(val rawLink: String) : Gateway
    data object CompleteOnboarding : Gateway
    data object ShowOnboarding : Gateway
    data object ShowConnectionSettings : Gateway
    data object DismissOnboarding : Gateway
    /** T5-F5: `GET /api/system/status` for Settings > Advanced > System status. */
    data object RefreshSystemStatus : Gateway

    data object UnlockVault : Vault
    data object LockVault : Vault
    data class GeneratePairingToken(
        val label: String,
        val agentType: String,
        val capabilities: List<String>
    ) : Vault
    data class RevokePairingToken(val tokenId: String) : Vault
    data class UpdatePairingToken(
        val tokenId: String,
        val label: String,
        val agentType: String,
        val capabilities: List<String>
    ) : Vault
    data class RegeneratePairingToken(val tokenId: String) : Vault
    data object ClearGeneratedPairingToken : Vault
}

/** T4-F2: a validated Direct Share destination (Hermes conversation on the active gateway). */
data class ShareTarget(val agentId: String, val sessionId: String)
