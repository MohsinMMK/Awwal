package com.universal.messenger.ui.chat

import com.universal.messenger.ui.theme.AwwalIcons
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.attachments.RichContentImporter
import com.universal.messenger.attachments.buildInputAttachment
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentSessionEntity
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.isActive
import com.universal.messenger.model.sessionSourceLabel
import com.universal.messenger.ui.input.rememberComposerTextFieldState
import com.universal.messenger.ui.voice.VoiceSettingsGroup
import com.universal.messenger.ui.voice.VoiceStatusBar
import com.universal.messenger.ui.voice.rememberVoiceMode
import com.universal.messenger.voice.PlaybackState
import com.universal.messenger.R
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.drop
import com.universal.messenger.ui.voice.DiscardDictationOnDraftSwitch
import com.universal.messenger.ui.voice.rememberComposerDictation
import com.universal.messenger.prefs.VoicePreferences
import com.universal.messenger.prefs.VoiceSettings
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.universal.messenger.ui.theme.AwwalActionRow
import com.universal.messenger.ui.theme.AwwalGroupDivider
import com.universal.messenger.ui.theme.AwwalSelectableRow
import com.universal.messenger.ui.theme.AwwalTonalGroup
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatMessage
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.MessageEditMode
import com.universal.messenger.viewmodel.conversationDraftKey
import java.text.DateFormat
import java.util.Date

data class ChatShellState(
    val activeAgentName: String,
    val activeAgentSubtitle: String,
    val messages: List<ChatMessageUi>,
    val timelineItems: List<ChatTimelineItem>,
    val noAgentSelectedState: NoAgentSelectedState?
)

private data class PendingDangerousCommand(
    val rawText: String,
    val command: InputCommandChip
)

fun ChatUiState.toChatShellState(): ChatShellState {
    val activeAgent = availableAgents.firstOrNull { it.agentId == activeAgentId }
    // T5-F3: the phone-local alias, if set (the gateway/Room name never changes).
    val activeAgentDisplayName = activeAgent?.let {
        com.universal.messenger.ui.shell.agentDisplayName(it.agentId, it.name, agentAliases)
    }
    val lastTurn = lastTurnEdit
    var previousBubbleAuthor: ChatMessageAuthor? = null
    val timelineItems = messages.mapIndexed { index, message ->
        when (message) {
            is ChatMessage.User -> {
                val author = ChatMessageAuthor.User
                ChatTimelineItem.Bubble(
                    ChatMessageUi(
                        id = "user-${message.messageId}-$index-${message.text.stableUiSuffix()}",
                        author = author,
                        text = message.text,
                        timestamp = formatChatTimestamp(message.timestamp),
                        showAuthorLabel = previousBubbleAuthor != author,
                        deliveryStatus = message.deliveryStatus,
                        retryCount = message.retryCount,
                        messageId = message.messageId,
                        canEdit = lastTurn != null && lastTurn.userMessageId == message.messageId,
                        editAsNewMessage = lastTurn?.mode == MessageEditMode.CopyToComposer
                    )
                ).also { previousBubbleAuthor = author }
            }

            is ChatMessage.Command -> ChatTimelineItem.CommandEvent(
                id = "command-$index-${message.text.stableUiSuffix()}",
                text = message.text
            ).also { previousBubbleAuthor = null }

            is ChatMessage.AgentText -> {
                val author = ChatMessageAuthor.Assistant
                ChatTimelineItem.Bubble(
                    ChatMessageUi(
                        // Persisted replies get stable LazyColumn keys from their Room id (T3-F2).
                        id = if (message.messageId > 0) {
                            "agent-${message.messageId}"
                        } else {
                            "agent-$index-${message.text.stableUiSuffix()}"
                        },
                        author = author,
                        text = message.text,
                        timestamp = formatChatTimestamp(message.timestamp),
                        authorLabel = activeAgentDisplayName,
                        showAuthorLabel = previousBubbleAuthor != author,
                        messageId = message.messageId,
                        canRegenerate = lastTurn?.mode == MessageEditMode.Rewind &&
                            message.messageId > 0 &&
                            lastTurn.agentMessageId == message.messageId
                    )
                ).also { previousBubbleAuthor = author }
            }

            is ChatMessage.GenerativeUiCard -> ChatTimelineItem.SduiCard(
                id = "sdui-$index-${message.cardId.ifBlank { message.schema.hashCode().toString() }}",
                schema = message.schema
            ).also { previousBubbleAuthor = null }
        }
    }
    val activeCardItem = activeGenerativeUi
        ?.takeIf { active ->
            timelineItems.none { it is ChatTimelineItem.SduiCard && it.schema == active }
        }
        ?.let { ChatTimelineItem.SduiCard(id = "sdui-active-${it.hashCode()}", schema = it) }
    val orderedItems = activeCardItem?.let { timelineItems + it } ?: timelineItems

    return ChatShellState(
        activeAgentName = activeAgentDisplayName ?: "No agent",
        activeAgentSubtitle = activeAgent?.dynamicSubtitle()
            ?: "Connect an agent to start chatting",
        messages = orderedItems.mapNotNull { (it as? ChatTimelineItem.Bubble)?.message },
        timelineItems = orderedItems,
        noAgentSelectedState = if (activeAgent == null) NoAgentSelectedState() else null
    )
}

@Composable
fun ChatIntegrationRoute(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    modifier: Modifier = Modifier,
    onBackClick: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    attachments: List<InputAttachment> = emptyList(),
    onAttachClick: () -> Unit = {},
    onRemoveAttachment: (InputAttachment) -> Unit = {},
    onClearAttachments: () -> Unit = {},
    onShareConversation: (String) -> Unit = {},
    consumePendingShare: Boolean = true,
    composerReady: Boolean = true,
    newRunsBlocked: Boolean = false
) {
    var agentPickerOpen by remember { mutableStateOf(false) }
    var optionsOpen by remember { mutableStateOf(false) }
    var renameTarget by remember(uiState.activeSessionId) { mutableStateOf<AgentSessionEntity?>(null) }
    var renameDraft by remember(uiState.activeSessionId) { mutableStateOf("") }
    var deleteTarget by remember(uiState.activeSessionId) { mutableStateOf<AgentSessionEntity?>(null) }
    var pendingDangerousCommand by remember(uiState.activeSessionId) {
        mutableStateOf<PendingDangerousCommand?>(null)
    }
    // T3-F2 confirmations: Rewind edits and regenerations cannot be undone. Saveable: the composer cleared itself
    // on send, so after an activity recreation (rotation, resize, theme) the dialog still holds the edited text.
    var pendingReplaceText by rememberSaveable(uiState.activeSessionId) { mutableStateOf<String?>(null) }
    // The turn the user chose to regenerate: (user message, agent reply) as shown when the menu item was picked.
    var pendingRegenerateAgentId by rememberSaveable(uiState.activeSessionId) { mutableStateOf<Int?>(null) }
    var pendingRegenerateUserId by rememberSaveable(uiState.activeSessionId) { mutableStateOf<Int?>(null) }

    BackHandler(
        enabled = renameTarget != null || deleteTarget != null || pendingDangerousCommand != null
    ) {
        when {
            deleteTarget != null -> deleteTarget = null
            renameTarget != null -> renameTarget = null
            pendingDangerousCommand != null -> pendingDangerousCommand = null
        }
    }

    val lastTurnEdit = uiState.lastTurnEdit
    // Close the regenerate confirmation when the latest turn is no longer the one it asks about (a sync from
    // another device, a new run): confirming must never rewind a turn the user did not see.
    LaunchedEffect(pendingRegenerateAgentId, pendingRegenerateUserId, lastTurnEdit) {
        val pending = pendingRegenerateAgentId ?: return@LaunchedEffect
        if (lastTurnEdit?.agentMessageId != pending || lastTurnEdit.userMessageId != pendingRegenerateUserId) {
            pendingRegenerateAgentId = null
            pendingRegenerateUserId = null
        }
    }
    val shellState = remember(
        uiState.messages,
        uiState.activeGenerativeUi,
        uiState.availableAgents,
        uiState.activeAgentId,
        uiState.agentAliases,
        lastTurnEdit
    ) {
        uiState.toChatShellState()
    }
    val context = LocalContext.current
    val localAttachments = remember(uiState.activeAgentId, uiState.activeSessionId) {
        mutableStateListOf<InputAttachment>().apply { addAll(attachments) }
    }
    val activeDraftKey = conversationDraftKey(uiState.activeAgentId, uiState.activeSessionId)
    val updateActiveDraft = remember(activeDraftKey) {
        { text: String ->
            onIntent(
                ChatIntent.UpdateComposerDraft(
                    agentId = uiState.activeAgentId,
                    sessionId = uiState.activeSessionId,
                    text = text
                )
            )
        }
    }
    // Hoisted state-based composer buffer (T2-F3); dictation and rich content write into it too.
    val composerState = rememberComposerTextFieldState(
        draftKey = activeDraftKey,
        text = uiState.composerDrafts[activeDraftKey].orEmpty(),
        onTextChange = updateActiveDraft,
        inboundReady = uiState.composerDraftsLoaded
    )
    val composerEnabled = composerReady && shellState.noAgentSelectedState == null
    val localAttachmentsRef = rememberUpdatedState(localAttachments)
    val autoSendRef = remember { mutableStateOf<(String) -> Unit>({}) }
    val voicePreferences = remember(context) { VoicePreferences(context.applicationContext) }
    val voiceSettings by voicePreferences.settings.collectAsStateWithLifecycle(initialValue = VoiceSettings())
    val voiceScope = rememberCoroutineScope()
    val updateVoiceSettings: ((VoiceSettings) -> VoiceSettings) -> Unit = { transform ->
        voiceScope.launch { voicePreferences.update(transform) }
    }
    // T2-F1 voice typing writes into the same hoisted composer state.
    val dictation = rememberComposerDictation(
        textFieldState = composerState,
        preferOnDevice = voiceSettings.preferOnDeviceRecognition,
        enabled = composerEnabled
    )
    // T2-F2 voice mode / read aloud. Auto-send goes through the same composer submit path.
    val voiceMode = rememberVoiceMode(
        settings = voiceSettings,
        onUpdateSettings = updateVoiceSettings,
        streamingState = uiState.streamingState,
        sessionKey = activeDraftKey,
        latestAgentIndex = uiState.messages.indexOfLast { it is ChatMessage.AgentText },
        dictation = dictation,
        composerState = composerState,
        // Mirrors HermesInputBar's canSubmit plus the update gate (text is checked by voice mode).
        canSubmit = {
            voiceAutoSendAllowed(
                composerEnabled = composerEnabled,
                streamingState = uiState.streamingState,
                cooldownActive = uiState.sendCooldown != null,
                hasAttachments = localAttachmentsRef.value.isNotEmpty(),
                newRunsBlocked = newRunsBlocked
            )
        },
        onAutoSend = { text -> autoSendRef.value(text) }
    )
    // Agent/session switch: stop listening, drop the uncommitted partial from the draft being left
    // (republished for that draft) and stop speech.
    DiscardDictationOnDraftSwitch(
        draftKey = activeDraftKey,
        dictation = dictation,
        textFieldState = composerState,
        publishDraft = updateActiveDraft,
        onSwitch = voiceMode::stop
    )
    LaunchedEffect(composerState) {
        // Typing in the composer stops speech (dictation never runs while speech plays).
        snapshotFlow { composerState.text.toString() }.drop(1).collect { voiceMode.stop() }
    }
    // The gateway advertises future attachment capabilities, but this client does not yet
    // implement the upload contract. Keep selection unavailable until delivery is end to end.
    val canPickPhoto = false
    val canPickDocument = false
    // Keyboard/paste/drop images (T2-F4) share the photo-picker gate: one source of truth.
    val acceptsRichContent = canPickPhoto
    val richContentImporter = remember(context) { RichContentImporter(context.applicationContext) }
    DisposableEffect(activeDraftKey) {
        // Unsent rich-content files belong to this draft's in-memory attachment list.
        val draftAttachments = localAttachments
        onDispose { richContentImporter.deleteInBackground(draftAttachments.toList()) }
    }
    DisposableEffect(richContentImporter) {
        onDispose { richContentImporter.clearAllInBackground() }
    }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val attachment = buildInputAttachment(context, uri)
            ?: return@rememberLauncherForActivityResult
        if (localAttachments.none { it.id == attachment.id }) localAttachments.add(attachment)
    }
    val documentPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val attachment = buildInputAttachment(context, uri)
            ?: return@rememberLauncherForActivityResult
        if (localAttachments.none { it.id == attachment.id }) localAttachments.add(attachment)
    }

    LaunchedEffect(
        consumePendingShare,
        uiState.pendingShareText,
        uiState.pendingShareAttachment
    ) {
        if (!consumePendingShare) return@LaunchedEffect
        uiState.pendingShareText?.let(updateActiveDraft)
        uiState.pendingShareAttachment?.let { attachment ->
            if (localAttachments.none { it.id == attachment.id }) {
                localAttachments.add(attachment)
            }
        }
        if (uiState.pendingShareText != null || uiState.pendingShareAttachment != null) {
            onIntent(ChatIntent.ClearPendingShare)
        }
    }

    val sendFromComposer: (String, List<InputAttachment>, InputCommandChip?) -> Unit =
        { prompt, sentAttachments, command ->
            dictation.cancel()
            voiceMode.stop()
            val editing = uiState.editingMessage
            if (editing != null && sentAttachments.isEmpty()) {
                // T3-F2: Rewind edits are destructive, so they are confirmed first.
                if (editing.mode == MessageEditMode.Rewind) {
                    pendingReplaceText = prompt
                } else {
                    onIntent(ChatIntent.SubmitEditedMessage(prompt))
                }
            } else if (prompt.trim().startsWith("/") && command?.slashName != null) {
                if (command.risk.equals("dangerous", ignoreCase = true)) {
                    pendingDangerousCommand = PendingDangerousCommand(prompt.trim(), command)
                } else {
                    onIntent(ChatIntent.ExecuteSlashCommand(prompt.trim(), command))
                }
            } else {
                onIntent(ChatIntent.SendMessage(prompt, sentAttachments))
            }
            if (sentAttachments.isNotEmpty()) {
                localAttachments.removeAll { sent ->
                    sentAttachments.any { it.id == sent.id }
                }
                richContentImporter.deleteInBackground(sentAttachments)
                onClearAttachments()
            }
        }
    autoSendRef.value = { text -> sendFromComposer(text, emptyList(), null) }
    val speakingMessageId = voiceMode.speakingKey?.let { key ->
        shellState.messages.firstOrNull { it.id == key }?.id
            ?: shellState.messages.lastOrNull {
                it.author == ChatMessageAuthor.Assistant && it.text == voiceMode.speakingText
            }?.id
    }
    val retryableCount = uiState.messages.count { message ->
        message is ChatMessage.User && message.deliveryStatus in setOf("queued", "failed")
    }
    val activeSession = uiState.availableSessions.firstOrNull {
        it.agentId == uiState.activeAgentId && it.sessionId == uiState.activeSessionId
    }
    ChatShell(
        activeAgentName = shellState.activeAgentName,
        activeAgentSubtitle = activeSession?.let { session ->
            "${session.title} · ${sessionSourceLabel(session.source)}"
        } ?: shellState.activeAgentSubtitle,
        messages = shellState.messages,
        listState = listState,
        timelineItems = shellState.timelineItems,
        modifier = modifier,
        inputPlaceholder = if (shellState.noAgentSelectedState == null) {
            "Message ${shellState.activeAgentName}…"
        } else {
            "Connect an agent to message"
        },
        runActivity = uiState.runActivity,
        attachments = localAttachments,
        commands = uiState.activeAgentCommands,
        commandCompletions = uiState.commandCompletions,
        commandCompletionReplaceFrom = uiState.commandCompletionReplaceFrom,
        isStreaming = uiState.streamingState.isActive(),
        streamingState = uiState.streamingState,
        sendCooldown = uiState.sendCooldown,
        chatError = uiState.error,
        connectionBanner = uiState.connectionBanner,
        liveStreamConnection = uiState.liveStreamConnection,
        onConnectionRetry = { onIntent(ChatIntent.RefreshGatewayConnectionStatus) },
        onConnectionReconnect = { onIntent(ChatIntent.ShowConnectionSettings) },
        noAgentSelectedState = shellState.noAgentSelectedState,
        onBackClick = onBackClick,
        onAgentClick = { agentPickerOpen = true },
        onOverflowClick = { optionsOpen = true },
        onPickPhoto = {
            if (canPickPhoto) {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
                onAttachClick()
            }
        },
        onPickDocument = {
            if (canPickDocument) {
                documentPickerLauncher.launch(arrayOf("*/*"))
                onAttachClick()
            }
        },
        canPickPhoto = canPickPhoto,
        canPickDocument = canPickDocument,
        composerEnabled = composerEnabled,
        draftKey = activeDraftKey,
        composerText = uiState.composerDrafts[activeDraftKey].orEmpty(),
        onComposerTextChange = updateActiveDraft,
        composerTextFieldState = composerState,
        onRetryMessage = { onIntent(ChatIntent.RetryMessage(it)) },
        onRetryRun = { onIntent(ChatIntent.RetryRun(it)) },
        onCheckRun = { onIntent(ChatIntent.CheckRun(it)) },
        onDeleteMessage = { onIntent(ChatIntent.DeleteMessage(it)) },
        onStopStreaming = { onIntent(ChatIntent.CancelStreaming) },
        onRemoveAttachment = { attachment ->
            localAttachments.removeAll { it.id == attachment.id }
            richContentImporter.deleteInBackground(listOf(attachment))
            onRemoveAttachment(attachment)
        },
        acceptsRichContent = acceptsRichContent,
        onRichContentAttachment = { attachment ->
            if (localAttachments.none { it.id == attachment.id }) localAttachments.add(attachment)
        },
        editingMessage = uiState.editingMessage,
        searchEnabled = shellState.messages.isNotEmpty() && shellState.noAgentSelectedState == null,
        searchCoversPartialHistory = (activeSession?.messageCount ?: 0) > shellState.messages.size,
        onCancelEdit = { onIntent(ChatIntent.CancelEditMessage) },
        onEditMessage = { messageId -> onIntent(ChatIntent.BeginEditMessage(messageId)) },
        onRegenerate = { messageId ->
            lastTurnEdit?.takeIf { it.agentMessageId == messageId }?.let { turn ->
                pendingRegenerateUserId = turn.userMessageId
                pendingRegenerateAgentId = messageId
            }
        },
        onSend = sendFromComposer,
        voiceInput = dictation.uiState,
        onMicClick = dictation::onMicClick,
        voiceStatus = {
            VoiceStatusBar(
                status = voiceMode.status,
                voiceModeOn = voiceSettings.voiceModeEnabled,
                agentName = shellState.activeAgentName,
                onStop = voiceMode::stopCycle,
                onTurnOff = voiceMode::turnOff
            )
        },
        onUserInteraction = voiceMode::stop,
        onReadAloud = if (voiceMode.canReadAloud) {
            { message: ChatMessageUi -> voiceMode.readAloud(message.id, message.text) }
        } else {
            null
        },
        speakingMessageId = speakingMessageId,
        onStopReading = voiceMode::stop,
        onUiAction = { action, payload ->
            onIntent(ChatIntent.RequestActionApproval(action, payload))
        },
        overlay = { _: PaddingValues ->
            when {
                uiState.pendingActionApproval != null -> {
                    PendingActionApprovalDialog(
                        pending = uiState.pendingActionApproval,
                        onApprove = { onIntent(ChatIntent.ApprovePendingAction) },
                        onReject = { onIntent(ChatIntent.RejectPendingAction) }
                    )
                }
                deleteTarget != null -> {
                    val session = requireNotNull(deleteTarget)
                    DeleteSessionDialog(
                        deleteSessionTitle = session.title,
                        onDismiss = { deleteTarget = null },
                        onConfirm = {
                            onIntent(ChatIntent.DeleteSession(session.agentId, session.sessionId))
                            deleteTarget = null
                        }
                    )
                }
                renameTarget != null -> {
                    val session = requireNotNull(renameTarget)
                    RenameSessionDialog(
                        value = renameDraft,
                        onValueChange = { renameDraft = it.take(80) },
                        onDismiss = { renameTarget = null },
                        onConfirm = {
                            onIntent(
                                ChatIntent.RenameSession(
                                    session.agentId,
                                    session.sessionId,
                                    renameDraft.trim()
                                )
                            )
                            renameTarget = null
                        }
                    )
                }
                pendingDangerousCommand != null -> {
                    val pending = requireNotNull(pendingDangerousCommand)
                    AlertDialog(
                        onDismissRequest = { pendingDangerousCommand = null },
                        title = { Text("Run ${pending.command.label}?") },
                        text = {
                            Text(
                                pending.command.description.ifBlank {
                                    "Hermes marked this command as dangerous. Review it before continuing."
                                }
                            )
                        },
                        confirmButton = {
                            Button(onClick = {
                                onIntent(ChatIntent.ExecuteSlashCommand(pending.rawText, pending.command))
                                pendingDangerousCommand = null
                            }) { Text("Run command") }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingDangerousCommand = null }) { Text("Cancel") }
                        }
                    )
                }
            }
        }
    )

    pendingReplaceText?.let { text ->
        AlertDialog(
            modifier = Modifier.testTag(ChatTestTags.ReplaceDialog),
            onDismissRequest = {
                pendingReplaceText = null
                updateActiveDraft(text)
            },
            title = { Text(stringResource(R.string.edit_replace_title)) },
            text = { Text(stringResource(R.string.edit_replace_text)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingReplaceText = null
                    onIntent(ChatIntent.SubmitEditedMessage(text))
                }) { Text(stringResource(R.string.edit_replace_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    // The composer cleared itself on send: give the text back.
                    pendingReplaceText = null
                    updateActiveDraft(text)
                }) { Text(stringResource(R.string.edit_replace_dismiss)) }
            }
        )
    }
    val regenerateUserId = pendingRegenerateUserId
    pendingRegenerateAgentId?.takeIf { regenerateUserId != null }?.let { agentMessageId ->
        val dismissRegenerate = {
            pendingRegenerateAgentId = null
            pendingRegenerateUserId = null
        }
        AlertDialog(
            modifier = Modifier.testTag(ChatTestTags.RegenerateDialog),
            onDismissRequest = dismissRegenerate,
            title = { Text(stringResource(R.string.regenerate_title)) },
            text = { Text(stringResource(R.string.regenerate_text)) },
            confirmButton = {
                TextButton(onClick = {
                    dismissRegenerate()
                    // The ViewModel re-checks this pair against the latest turn before rewinding.
                    onIntent(ChatIntent.RegenerateResponse(requireNotNull(regenerateUserId), agentMessageId))
                }) { Text(stringResource(R.string.regenerate_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = dismissRegenerate) {
                    Text(stringResource(R.string.regenerate_dismiss))
                }
            }
        )
    }

    if (optionsOpen) {
        ChatOptionsSheet(
            activeSession = activeSession,
            hasMessages = uiState.messages.isNotEmpty(),
            retryableCount = retryableCount,
            canSwitchConversation = uiState.activeAgentId == "hermes",
            voiceSettings = {
                VoiceSettingsGroup(
                    settings = voiceSettings,
                    onDeviceRecognitionAvailable = dictation.onDeviceRecognitionAvailable,
                    ttsUnavailableMessage = ttsUnavailableMessage(voiceMode.playbackState),
                    onUpdate = updateVoiceSettings
                )
            },
            onDismiss = { optionsOpen = false },
            onNewChat = {
                optionsOpen = false
                onIntent(ChatIntent.StartNewSession(uiState.activeAgentId))
            },
            onSwitchConversation = {
                optionsOpen = false
                onIntent(ChatIntent.OpenSessionPicker)
            },
            onShare = {
                optionsOpen = false
                onShareConversation(
                    buildConversationShareText(shellState.activeAgentName, uiState.messages)
                )
            },
            onRetryNext = {
                optionsOpen = false
                onIntent(ChatIntent.RetryFailedMessages)
            },
            onRename = { session ->
                optionsOpen = false
                renameDraft = session.title
                renameTarget = session
            },
            onTogglePin = { session ->
                onIntent(
                    ChatIntent.SetSessionPinned(
                        session.agentId,
                        session.sessionId,
                        !session.pinned
                    )
                )
            },
            onToggleArchive = { session ->
                onIntent(
                    ChatIntent.SetSessionArchived(
                        session.agentId,
                        session.sessionId,
                        !session.archived
                    )
                )
            },
            onDelete = { session ->
                optionsOpen = false
                deleteTarget = session
            }
        )
    }

    if (agentPickerOpen) {
        AgentPickerSheet(
            agents = uiState.availableAgents,
            agentAliases = uiState.agentAliases,
            selectedAgentId = uiState.activeAgentId,
            onDismiss = { agentPickerOpen = false },
            onAgentSelected = { agentId ->
                agentPickerOpen = false
                onIntent(ChatIntent.SwitchAgent(agentId))
            }
        )
    }
    if (uiState.showSessionPicker) {
        SessionPickerSheet(
            sessions = uiState.availableSessions.filter { it.agentId == uiState.activeAgentId },
            selectedSessionId = uiState.activeSessionId,
            onDismiss = { onIntent(ChatIntent.DismissSessionPicker) },
            onSessionSelected = { session ->
                onIntent(ChatIntent.DismissSessionPicker)
                onIntent(ChatIntent.OpenChat(session.agentId, session.sessionId))
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatOptionsSheet(
    activeSession: AgentSessionEntity?,
    hasMessages: Boolean,
    retryableCount: Int,
    canSwitchConversation: Boolean,
    voiceSettings: @Composable () -> Unit,
    onDismiss: () -> Unit,
    onNewChat: () -> Unit,
    onSwitchConversation: () -> Unit,
    onShare: () -> Unit,
    onRetryNext: () -> Unit,
    onRename: (AgentSessionEntity) -> Unit,
    onTogglePin: (AgentSessionEntity) -> Unit,
    onToggleArchive: (AgentSessionEntity) -> Unit,
    onDelete: (AgentSessionEntity) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = LocalAwwalTokens.current.spacing.lg,
                    end = LocalAwwalTokens.current.spacing.lg,
                    bottom = LocalAwwalTokens.current.spacing.xl
                ),
            verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.md)
        ) {
            Text(
                text = "Chat options",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            AwwalTonalGroup {
                AwwalActionRow(
                    icon = AwwalIcons.AddComment,
                    headline = "New conversation",
                    supporting = "Start a clean session with this agent.",
                    onClick = onNewChat
                )
                AwwalGroupDivider()
                if (canSwitchConversation) {
                    AwwalActionRow(
                        icon = AwwalIcons.History,
                        headline = "Switch conversation",
                        supporting = "Resume any Hermes session, including external conversations.",
                        onClick = onSwitchConversation
                    )
                    AwwalGroupDivider()
                }
                AwwalActionRow(
                    icon = AwwalIcons.Share,
                    headline = "Share conversation",
                    supporting = "Share a plain-text copy using Android.",
                    enabled = hasMessages,
                    onClick = onShare
                )
                if (retryableCount > 0) {
                    AwwalGroupDivider()
                    AwwalActionRow(
                        icon = AwwalIcons.Refresh,
                        headline = "Retry next message",
                        supporting = "$retryableCount queued or failed in this conversation.",
                        onClick = onRetryNext
                    )
                }
            }

            voiceSettings()

            activeSession?.let { session ->
                Text(
                    text = "Current conversation",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                AwwalTonalGroup {
                    AwwalActionRow(
                        icon = AwwalIcons.Edit,
                        headline = "Rename",
                        supporting = session.title,
                        onClick = { onRename(session) }
                    )
                    AwwalGroupDivider()
                    AwwalActionRow(
                        icon = AwwalIcons.PushPin,
                        headline = if (session.pinned) "Unpin" else "Pin",
                        supporting = "Control where this conversation appears on Home.",
                        onClick = { onTogglePin(session) }
                    )
                    AwwalGroupDivider()
                    AwwalActionRow(
                        icon = AwwalIcons.Archive,
                        headline = if (session.archived) "Unarchive" else "Archive",
                        supporting = "Move this conversation without deleting it.",
                        onClick = { onToggleArchive(session) }
                    )
                    if (session.canDelete) {
                        AwwalGroupDivider()
                        AwwalActionRow(
                            icon = AwwalIcons.Delete,
                            headline = "Delete conversation",
                            supporting = "Remove its local messages and activity.",
                            onClick = { onDelete(session) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionPickerSheet(
    sessions: List<AgentSessionEntity>,
    selectedSessionId: String,
    onDismiss: () -> Unit,
    onSessionSelected: (AgentSessionEntity) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = LocalAwwalTokens.current.spacing.lg,
                    end = LocalAwwalTokens.current.spacing.lg,
                    bottom = LocalAwwalTokens.current.spacing.xl
                ),
            verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.md)
        ) {
            Text("Hermes conversations", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Stored Hermes sessions can resume across Awwal, Telegram, desktop, and API surfaces.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (sessions.isEmpty()) {
                Text("No Hermes sessions are available yet.")
            } else {
                AwwalTonalGroup {
                    sessions.forEachIndexed { index, session ->
                        AwwalSelectableRow(
                            icon = AwwalIcons.History,
                            headline = session.title.ifBlank { "Hermes conversation" },
                            supporting = listOfNotNull(
                                sessionSourceLabel(session.source),
                                session.summary.takeIf { it.isNotBlank() }
                            ).joinToString(" · "),
                            selected = session.sessionId == selectedSessionId,
                            onClick = { onSessionSelected(session) }
                        )
                        if (index < sessions.lastIndex) AwwalGroupDivider()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentPickerSheet(
    agents: List<AgentEntity>,
    agentAliases: Map<String, String>,
    selectedAgentId: String,
    onDismiss: () -> Unit,
    onAgentSelected: (String) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = LocalAwwalTokens.current.spacing.lg,
                    end = LocalAwwalTokens.current.spacing.lg,
                    bottom = LocalAwwalTokens.current.spacing.xl
                ),
            verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.md)
        ) {
            Text(
                text = "Choose agent",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Only agents discovered through your Awwal gateway appear here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (agents.isEmpty()) {
                Text(
                    text = "No agents are connected yet. Use the global connect action to run setup.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                AwwalTonalGroup {
                    agents.forEachIndexed { index, agent ->
                        val selected = agent.agentId == selectedAgentId
                        AwwalSelectableRow(
                            icon = AwwalIcons.SmartToy,
                            headline = com.universal.messenger.ui.shell.agentDisplayName(
                                agent.agentId,
                                agent.name,
                                agentAliases
                            ),
                            supporting = agent.dynamicSubtitle(),
                            selected = selected,
                            onClick = { onAgentSelected(agent.agentId) },
                            trailingContent = {
                                if (selected) {
                                    Icon(
                                        imageVector = AwwalIcons.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        )
                        if (index < agents.lastIndex) AwwalGroupDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun RenameSessionDialog(
    value: String,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename conversation") },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text("Conversation name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = value.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ttsUnavailableMessage(state: PlaybackState): String? {
    val unavailable = state as? PlaybackState.Unavailable ?: return null
    return when (unavailable.reason) {
        PlaybackState.Unavailable.Reason.Language -> {
            val locale = LocalLocale.current.platformLocale
            stringResource(R.string.voice_tts_language_unavailable, locale.getDisplayLanguage(locale))
        }
        PlaybackState.Unavailable.Reason.Engine -> stringResource(R.string.voice_tts_unavailable)
    }
}

private fun String.stableUiSuffix(): String =
    hashCode().toUInt().toString(16).take(8)

private fun formatChatTimestamp(timestamp: Long): String =
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestamp))

private fun AgentEntity.dynamicSubtitle(): String {
    description.trim().takeIf { it.isNotBlank() }?.let { return it }
    val capabilitySummary = capabilities
        .split(',')
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .take(3)
        .joinToString(" • ") { capability ->
            capability.replaceFirstChar { it.uppercase() }
        }
    return capabilitySummary.ifBlank { "Connected through gateway" }
}

/**
 * Whether hands-free dictation may be sent automatically (T2-F2). It mirrors the composer's own
 * submit gate and also respects the update gate: when an update blocks new runs, `MainActivity`
 * would drop the send, so the dictated text must stay in the composer instead of being cleared.
 */
internal fun voiceAutoSendAllowed(
    composerEnabled: Boolean,
    streamingState: StreamingState,
    cooldownActive: Boolean,
    hasAttachments: Boolean,
    newRunsBlocked: Boolean
): Boolean = composerEnabled &&
    !streamingState.isActive() &&
    !cooldownActive &&
    !hasAttachments &&
    !newRunsBlocked
