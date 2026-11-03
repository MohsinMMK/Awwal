package com.universal.messenger.viewmodel

internal class ChatStreamInteractor(
    private val onSendMessage: (ChatIntent.SendMessage) -> Unit,
    private val onExecuteSlashCommand: (ChatIntent.ExecuteSlashCommand) -> Unit,
    private val onRequestActionApproval: (ChatIntent.RequestActionApproval) -> Unit,
    private val onExecuteUiAction: (ChatIntent.ExecuteUiAction) -> Unit,
    private val onApprovePendingAction: () -> Unit,
    private val onRejectPendingAction: () -> Unit,
    private val onRetryMessage: (ChatIntent.RetryMessage) -> Unit,
    private val onRetryRun: (ChatIntent.RetryRun) -> Unit,
    private val onCheckRun: (ChatIntent.CheckRun) -> Unit,
    private val onRetryFailedMessages: () -> Unit,
    private val onDeleteMessage: (ChatIntent.DeleteMessage) -> Unit,
    private val onApplySharedContent: (ChatIntent.ApplySharedContent) -> Unit,
    private val onClearPendingShare: () -> Unit,
    private val onUpdateComposerDraft: (ChatIntent.UpdateComposerDraft) -> Unit,
    private val onCancelStreaming: () -> Unit,
    private val onShowInlineMessage: (ChatIntent.ShowInlineMessage) -> Unit,
    private val onBeginEditMessage: (ChatIntent.BeginEditMessage) -> Unit,
    private val onCancelEditMessage: () -> Unit,
    private val onSubmitEditedMessage: (ChatIntent.SubmitEditedMessage) -> Unit,
    private val onRegenerateResponse: (ChatIntent.RegenerateResponse) -> Unit
) {
    fun handle(intent: ChatIntent.Stream) {
        when (intent) {
            is ChatIntent.SendMessage -> onSendMessage(intent)
            is ChatIntent.ExecuteSlashCommand -> onExecuteSlashCommand(intent)
            is ChatIntent.RequestActionApproval -> onRequestActionApproval(intent)
            is ChatIntent.ExecuteUiAction -> onExecuteUiAction(intent)
            ChatIntent.ApprovePendingAction -> onApprovePendingAction()
            ChatIntent.RejectPendingAction -> onRejectPendingAction()
            is ChatIntent.RetryMessage -> onRetryMessage(intent)
            is ChatIntent.RetryRun -> onRetryRun(intent)
            is ChatIntent.CheckRun -> onCheckRun(intent)
            ChatIntent.RetryFailedMessages -> onRetryFailedMessages()
            is ChatIntent.DeleteMessage -> onDeleteMessage(intent)
            is ChatIntent.ApplySharedContent -> onApplySharedContent(intent)
            ChatIntent.ClearPendingShare -> onClearPendingShare()
            is ChatIntent.UpdateComposerDraft -> onUpdateComposerDraft(intent)
            ChatIntent.CancelStreaming -> onCancelStreaming()
            is ChatIntent.ShowInlineMessage -> onShowInlineMessage(intent)
            is ChatIntent.BeginEditMessage -> onBeginEditMessage(intent)
            ChatIntent.CancelEditMessage -> onCancelEditMessage()
            is ChatIntent.SubmitEditedMessage -> onSubmitEditedMessage(intent)
            is ChatIntent.RegenerateResponse -> onRegenerateResponse(intent)
        }
    }
}

internal class ChatSessionInteractor(
    private val onOpenChat: (ChatIntent.OpenChat) -> Unit,
    private val onStartNewSession: (ChatIntent.StartNewSession) -> Unit,
    private val onRenameSession: (ChatIntent.RenameSession) -> Unit,
    private val onDeleteSession: (ChatIntent.DeleteSession) -> Unit,
    private val onSetInboxSearchQuery: (ChatIntent.SetInboxSearchQuery) -> Unit,
    private val onSetInboxFilter: (ChatIntent.SetInboxFilter) -> Unit,
    private val onSetSessionPinned: (ChatIntent.SetSessionPinned) -> Unit,
    private val onSetSessionArchived: (ChatIntent.SetSessionArchived) -> Unit,
    private val onOpenSessionPicker: () -> Unit,
    private val onDismissSessionPicker: () -> Unit,
    private val onRefreshInbox: () -> Unit,
    private val onConversationVisibilityChanged: (ChatIntent.ConversationVisibilityChanged) -> Unit = {}
) {
    fun handle(intent: ChatIntent.Session) {
        when (intent) {
            is ChatIntent.OpenChat -> onOpenChat(intent)
            is ChatIntent.StartNewSession -> onStartNewSession(intent)
            is ChatIntent.RenameSession -> onRenameSession(intent)
            is ChatIntent.DeleteSession -> onDeleteSession(intent)
            is ChatIntent.SetInboxSearchQuery -> onSetInboxSearchQuery(intent)
            is ChatIntent.SetInboxFilter -> onSetInboxFilter(intent)
            is ChatIntent.SetSessionPinned -> onSetSessionPinned(intent)
            is ChatIntent.SetSessionArchived -> onSetSessionArchived(intent)
            ChatIntent.OpenSessionPicker -> onOpenSessionPicker()
            ChatIntent.DismissSessionPicker -> onDismissSessionPicker()
            ChatIntent.RefreshInbox -> onRefreshInbox()
            is ChatIntent.ConversationVisibilityChanged -> onConversationVisibilityChanged(intent)
        }
    }
}

internal class ChatAgentInteractor(
    private val onSwitchAgent: (ChatIntent.SwitchAgent) -> Unit,
    private val onRegisterAgent: (ChatIntent.RegisterAgent) -> Unit,
    private val onRefreshAgentHealth: (ChatIntent.RefreshAgentHealth) -> Unit,
    private val onRemoveAgent: (ChatIntent.RemoveAgent) -> Unit,
    private val onOpenAgents: () -> Unit,
    private val onConnectHermesOneTap: () -> Unit,
    private val onRefreshAgents: () -> Unit,
    private val onSetAgentAlias: (ChatIntent.SetAgentAlias) -> Unit,
    private val onSetDefaultAgent: (ChatIntent.SetDefaultAgent) -> Unit,
    private val onLoadAgentDetails: (ChatIntent.LoadAgentDetails) -> Unit,
    private val onDismissAgentDetails: () -> Unit
) {
    fun handle(intent: ChatIntent.Agent) {
        when (intent) {
            is ChatIntent.SwitchAgent -> onSwitchAgent(intent)
            is ChatIntent.RegisterAgent -> onRegisterAgent(intent)
            is ChatIntent.RefreshAgentHealth -> onRefreshAgentHealth(intent)
            is ChatIntent.RemoveAgent -> onRemoveAgent(intent)
            ChatIntent.OpenAgents -> onOpenAgents()
            ChatIntent.ConnectHermesOneTap -> onConnectHermesOneTap()
            ChatIntent.RefreshAgents -> onRefreshAgents()
            is ChatIntent.SetAgentAlias -> onSetAgentAlias(intent)
            is ChatIntent.SetDefaultAgent -> onSetDefaultAgent(intent)
            is ChatIntent.LoadAgentDetails -> onLoadAgentDetails(intent)
            ChatIntent.DismissAgentDetails -> onDismissAgentDetails()
        }
    }
}

internal class ChatGatewayInteractor(
    private val onUpdateGatewayBaseUrl: (ChatIntent.UpdateGatewayBaseUrl) -> Unit,
    private val onUpdateGatewayApiKey: (ChatIntent.UpdateGatewayApiKey) -> Unit,
    private val onUpdateGatewayCredentials: (ChatIntent.UpdateGatewayCredentials) -> Unit,
    private val onResetGatewayBaseUrl: () -> Unit,
    private val onResetGatewayApiKey: () -> Unit,
    private val onRefreshGatewayConnectionStatus: () -> Unit,
    private val onRefreshAuditEvents: () -> Unit,
    private val onRefreshDevices: () -> Unit,
    private val onRevokeDevice: (ChatIntent.RevokeDevice) -> Unit,
    private val onApplyConnectionBundle: (ChatIntent.ApplyConnectionBundle) -> Unit,
    private val onApplyConnectionLink: (ChatIntent.ApplyConnectionLink) -> Unit,
    private val onStageConnectionLink: (ChatIntent.StageConnectionLink) -> Unit,
    private val onCompleteOnboarding: () -> Unit,
    private val onShowOnboarding: () -> Unit,
    private val onShowConnectionSettings: () -> Unit,
    private val onDismissOnboarding: () -> Unit,
    private val onRefreshSystemStatus: () -> Unit
) {
    fun handle(intent: ChatIntent.Gateway) {
        when (intent) {
            is ChatIntent.UpdateGatewayBaseUrl -> onUpdateGatewayBaseUrl(intent)
            is ChatIntent.UpdateGatewayApiKey -> onUpdateGatewayApiKey(intent)
            is ChatIntent.UpdateGatewayCredentials -> onUpdateGatewayCredentials(intent)
            ChatIntent.ResetGatewayBaseUrl -> onResetGatewayBaseUrl()
            ChatIntent.ResetGatewayApiKey -> onResetGatewayApiKey()
            ChatIntent.RefreshGatewayConnectionStatus -> onRefreshGatewayConnectionStatus()
            ChatIntent.RefreshAuditEvents -> onRefreshAuditEvents()
            ChatIntent.RefreshDevices -> onRefreshDevices()
            is ChatIntent.RevokeDevice -> onRevokeDevice(intent)
            is ChatIntent.ApplyConnectionBundle -> onApplyConnectionBundle(intent)
            is ChatIntent.ApplyConnectionLink -> onApplyConnectionLink(intent)
            is ChatIntent.StageConnectionLink -> onStageConnectionLink(intent)
            ChatIntent.CompleteOnboarding -> onCompleteOnboarding()
            ChatIntent.ShowOnboarding -> onShowOnboarding()
            ChatIntent.ShowConnectionSettings -> onShowConnectionSettings()
            ChatIntent.DismissOnboarding -> onDismissOnboarding()
            ChatIntent.RefreshSystemStatus -> onRefreshSystemStatus()
        }
    }
}

internal class ChatVaultInteractor(
    private val onUnlockVault: () -> Unit,
    private val onLockVault: () -> Unit,
    private val onGeneratePairingToken: (ChatIntent.GeneratePairingToken) -> Unit,
    private val onRevokePairingToken: (ChatIntent.RevokePairingToken) -> Unit,
    private val onUpdatePairingToken: (ChatIntent.UpdatePairingToken) -> Unit,
    private val onRegeneratePairingToken: (ChatIntent.RegeneratePairingToken) -> Unit,
    private val onClearGeneratedPairingToken: () -> Unit
) {
    fun handle(intent: ChatIntent.Vault) {
        when (intent) {
            ChatIntent.UnlockVault -> onUnlockVault()
            ChatIntent.LockVault -> onLockVault()
            is ChatIntent.GeneratePairingToken -> onGeneratePairingToken(intent)
            is ChatIntent.RevokePairingToken -> onRevokePairingToken(intent)
            is ChatIntent.UpdatePairingToken -> onUpdatePairingToken(intent)
            is ChatIntent.RegeneratePairingToken -> onRegeneratePairingToken(intent)
            ChatIntent.ClearGeneratedPairingToken -> onClearGeneratedPairingToken()
        }
    }
}
