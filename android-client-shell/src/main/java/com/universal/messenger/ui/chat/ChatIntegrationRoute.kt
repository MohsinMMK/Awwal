package com.universal.messenger.ui.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.universal.messenger.attachments.buildInputAttachment
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.ui.agents.AgentProfileSelector
import com.universal.messenger.ui.agents.toAgentPickerModel
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatMessage
import com.universal.messenger.viewmodel.ChatUiState
import kotlinx.serialization.json.JsonObject

data class ChatShellState(
    val activeAgentName: String,
    val activeAgentSubtitle: String,
    val messages: List<ChatMessageUi>,
    val timelineItems: List<ChatTimelineItem>,
    val cardPayloads: List<JsonObject>,
    val fileOcrPayload: JsonObject?,
    val offlineModeState: OfflineModeState,
    val noAgentSelectedState: NoAgentSelectedState?
)

fun ChatUiState.toChatShellState(
    offlineModeState: OfflineModeState = OfflineModeState(
        enabled = false,
        label = "Agent gateway",
        detail = "Connected agents stream through the Hermes gateway."
    )
): ChatShellState {
    val agents = availableAgents
    val activeAgent = agents.firstOrNull { it.agentId == activeAgentId }
    val timelineItems = messages.mapIndexed { index, message ->
        when (message) {
            is ChatMessage.User -> ChatTimelineItem.Bubble(
                ChatMessageUi(
                    id = "user-${message.messageId}-$index-${message.text.stableUiSuffix()}",
                    author = ChatMessageAuthor.User,
                    text = message.text,
                    timestamp = "now",
                    deliveryStatus = message.deliveryStatus,
                    retryCount = message.retryCount,
                    messageId = message.messageId
                )
            )
            is ChatMessage.Command -> ChatTimelineItem.CommandEvent(
                id = "command-$index-${message.text.stableUiSuffix()}",
                text = message.text
            )
            is ChatMessage.AgentText -> ChatTimelineItem.Bubble(
                ChatMessageUi(
                    id = "agent-$index-${message.text.stableUiSuffix()}",
                    author = ChatMessageAuthor.Assistant,
                    text = message.text,
                    timestamp = "now",
                    authorLabel = activeAgent?.name
                )
            )
            is ChatMessage.GenerativeUiCard -> ChatTimelineItem.SduiCard(
                id = "sdui-$index-${message.cardId.ifBlank { message.schema.hashCode().toString() }}",
                schema = message.schema
            )
        }
    }
    val activeCardItem = activeGenerativeUi
        ?.takeIf { active -> timelineItems.none { it is ChatTimelineItem.SduiCard && it.schema == active } }
        ?.let { ChatTimelineItem.SduiCard(id = "sdui-active-${it.hashCode()}", schema = it) }
    val orderedItems = activeCardItem?.let { timelineItems + it } ?: timelineItems
    val messageRows = orderedItems.mapNotNull { (it as? ChatTimelineItem.Bubble)?.message }

    return ChatShellState(
        activeAgentName = activeAgent?.name ?: "No agent",
        activeAgentSubtitle = activeAgent?.dynamicSubtitle() ?: "Connect an agent to start chatting",
        messages = messageRows,
        timelineItems = orderedItems,
        cardPayloads = emptyList(),
        fileOcrPayload = null,
        offlineModeState = offlineModeState,
        noAgentSelectedState = if (activeAgent == null) NoAgentSelectedState() else null
    )
}

@Composable
fun ChatIntegrationRoute(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onBackClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    attachments: List<InputAttachment> = emptyList(),
    onAttachClick: () -> Unit = {},
    onRemoveAttachment: (InputAttachment) -> Unit = {},
    onClearAttachments: () -> Unit = {},
    onVoiceMockClick: (() -> Unit)? = null,
    onShareConversation: (String) -> Unit = {},
    offlineModeState: OfflineModeState = OfflineModeState(
        enabled = false,
        label = "Agent gateway",
        detail = "Streams, cards, file/OCR, and actions route through the selected connected agent."
    )
) {
    var pickerOpen by remember { mutableStateOf(false) }
    var detailsOpen by remember { mutableStateOf(false) }
    var renameDraft by remember(uiState.activeSessionId) { mutableStateOf("") }
    var renameAgentId by remember(uiState.activeSessionId) { mutableStateOf<String?>(null) }
    var renameSessionId by remember(uiState.activeSessionId) { mutableStateOf<String?>(null) }
    var deleteAgentId by remember(uiState.activeSessionId) { mutableStateOf<String?>(null) }
    var deleteSessionId by remember(uiState.activeSessionId) { mutableStateOf<String?>(null) }
    var deleteSessionTitle by remember(uiState.activeSessionId) { mutableStateOf("") }
    var commandPaletteOpen by remember { mutableStateOf(false) }
    val shellState = remember(
        uiState.messages,
        uiState.activeGenerativeUi,
        uiState.availableAgents,
        uiState.activeAgentId,
        offlineModeState
    ) {
        uiState.toChatShellState(offlineModeState)
    }
    val agents = remember(uiState.availableAgents) {
        uiState.availableAgents.map { it.toAgentPickerModel() }
    }
    val context = LocalContext.current
    val localAttachments = remember(uiState.activeAgentId, uiState.activeSessionId) {
        mutableStateListOf<InputAttachment>().apply { addAll(attachments) }
    }
    var composerInitialText by remember(uiState.activeAgentId, uiState.activeSessionId) {
        mutableStateOf("")
    }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val attachment = buildInputAttachment(context, uri) ?: return@rememberLauncherForActivityResult
        if (localAttachments.none { it.id == attachment.id }) {
            localAttachments.add(attachment)
        }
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
        val attachment = buildInputAttachment(context, uri) ?: return@rememberLauncherForActivityResult
        if (localAttachments.none { it.id == attachment.id }) {
            localAttachments.add(attachment)
        }
    }
    LaunchedEffect(uiState.pendingShareText, uiState.pendingShareAttachment) {
        uiState.pendingShareText?.let { composerInitialText = it }
        uiState.pendingShareAttachment?.let { attachment ->
            if (localAttachments.none { it.id == attachment.id }) {
                localAttachments.add(attachment)
            }
        }
        if (uiState.pendingShareText != null || uiState.pendingShareAttachment != null) {
            onIntent(ChatIntent.ClearPendingShare)
        }
    }
    val failedUserMessageCount = uiState.messages.count {
        it is ChatMessage.User && it.deliveryStatus in setOf("failed", "queued")
    }

    ChatShell(
        activeAgentName = shellState.activeAgentName,
        activeAgentSubtitle = shellState.activeAgentSubtitle,
        messages = shellState.messages,
        listState = listState,
        timelineItems = shellState.timelineItems,
        modifier = modifier,
        inputPlaceholder = "Message ${shellState.activeAgentName}...",
        cardPayloads = shellState.cardPayloads,
        fileOcrPayload = shellState.fileOcrPayload,
        thoughts = uiState.activeThoughts,
        attachments = localAttachments,
        commands = uiState.activeAgentCommands,
        isStreaming = uiState.isLoading,
        streamingState = uiState.streamingState,
        offlineModeState = shellState.offlineModeState,
        noAgentSelectedState = shellState.noAgentSelectedState,
        thoughtDisplayMode = uiState.thoughtDisplayMode,
        onThoughtDisplayModeChange = { onIntent(ChatIntent.SetThoughtDisplayMode(it)) },
        onBackClick = onBackClick,
        onAgentClick = { pickerOpen = true },
        onOverflowClick = { detailsOpen = true },
        onCommandPaletteClick = {
            if (uiState.activeAgentCommands.isNotEmpty()) {
                commandPaletteOpen = true
            }
        },
        onPickPhoto = {
            photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            onAttachClick()
        },
        onPickDocument = {
            documentPickerLauncher.launch(arrayOf("*/*"))
            onAttachClick()
        },
        composerInitialText = composerInitialText,
        onRetryMessage = { messageId -> onIntent(ChatIntent.RetryMessage(messageId)) },
        onDeleteMessage = { messageId -> onIntent(ChatIntent.DeleteMessage(messageId)) },
        onRemoveAttachment = { attachment ->
            localAttachments.removeAll { it.id == attachment.id }
            onRemoveAttachment(attachment)
        },
        onSend = { prompt: String, sentAttachments: List<InputAttachment>, command: InputCommandChip? ->
            if (prompt.trim().startsWith("/") && command?.slashName != null) {
                onIntent(ChatIntent.ExecuteSlashCommand(prompt.trim(), command))
            } else {
                onIntent(ChatIntent.SendMessage(prompt, sentAttachments))
            }
            if (sentAttachments.isNotEmpty()) {
                localAttachments.removeAll { sent -> sentAttachments.any { it.id == sent.id } }
                onClearAttachments()
            }
        },
        onVoiceMockClick = onVoiceMockClick,
        onUiAction = { action, payload -> onIntent(ChatIntent.RequestActionApproval(action, payload)) },
        overlay = { _: PaddingValues ->
            if (detailsOpen) {
                val tokens = LocalHermesTokens.current
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.52f))
                        .clickable { detailsOpen = false }
                )
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.lg)
                        .clip(tokens.radius.largeShape),
                    color = tokens.surfaces.panel.copy(alpha = 0.98f),
                    border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default),
                    shape = tokens.radius.largeShape
                ) {
                    Column(
                        modifier = Modifier.padding(tokens.spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
                    ) {
                        Text(
                            text = "Chat options",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium
                        )
                        AssistChip(
                            enabled = uiState.activeAgentId.isNotBlank(),
                            onClick = {
                                detailsOpen = false
                                onIntent(ChatIntent.StartNewSession(uiState.activeAgentId))
                            },
                            label = { Text("New chat") }
                        )
                        AssistChip(
                            enabled = uiState.messages.isNotEmpty(),
                            onClick = {
                                detailsOpen = false
                                onShareConversation(
                                    buildConversationShareText(shellState.activeAgentName, uiState.messages)
                                )
                            },
                            label = { Text("Share conversation") }
                        )
                        if (failedUserMessageCount > 0) {
                            AssistChip(
                                onClick = { onIntent(ChatIntent.RetryFailedMessages) },
                                label = { Text("Retry $failedUserMessageCount failed message${if (failedUserMessageCount == 1) "" else "s"}") }
                            )
                        }
                        Text(
                            text = "Sessions",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                        if (uiState.availableSessions.isEmpty()) {
                            Text(
                                text = "No conversations yet. Start a new chat after connecting an agent.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        uiState.availableSessions.forEach { session ->
                            val isActiveSession = session.agentId == uiState.activeAgentId && session.sessionId == uiState.activeSessionId
                            Surface(
                                onClick = {
                                    detailsOpen = false
                                    onIntent(ChatIntent.OpenChat(session.agentId, session.sessionId))
                                },
                                color = tokens.surfaces.panelRaised,
                                border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.subtle),
                                shape = tokens.radius.largeShape
                            ) {
                                Column(
                                    modifier = Modifier.padding(tokens.spacing.md),
                                    verticalArrangement = Arrangement.spacedBy(tokens.spacing.xxs)
                                ) {
                                    Text(
                                        text = if (isActiveSession) "${session.title} · active" else session.title,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = session.summary.ifBlank { "No messages yet" },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm)) {
                                        TextButton(onClick = {
                                            renameDraft = session.title
                                            renameAgentId = session.agentId
                                            renameSessionId = session.sessionId
                                        }) {
                                            Text("Rename")
                                        }
                                        TextButton(
                                            onClick = {
                                                onIntent(
                                                    ChatIntent.SetSessionPinned(
                                                        session.agentId,
                                                        session.sessionId,
                                                        !session.pinned
                                                    )
                                                )
                                            }
                                        ) {
                                            Text(if (session.pinned) "Unpin" else "Pin")
                                        }
                                        TextButton(
                                            onClick = {
                                                onIntent(
                                                    ChatIntent.SetSessionArchived(
                                                        session.agentId,
                                                        session.sessionId,
                                                        !session.archived
                                                    )
                                                )
                                            }
                                        ) {
                                            Text(if (session.archived) "Unarchive" else "Archive")
                                        }
                                        TextButton(
                                            onClick = {
                                                deleteAgentId = session.agentId
                                                deleteSessionId = session.sessionId
                                                deleteSessionTitle = session.title
                                            }
                                        ) {
                                            Text("Delete")
                                        }
                                    }
                                }
                            }
                        }
                        if (renameDraft.isNotBlank()) {
                            OutlinedTextField(
                                value = renameDraft,
                                onValueChange = { renameDraft = it.take(80) },
                                label = { Text("Session title") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm)) {
                                TextButton(onClick = {
                                    renameDraft = ""
                                    renameAgentId = null
                                    renameSessionId = null
                                }) {
                                    Text("Cancel")
                                }
                                TextButton(
                                    enabled = renameDraft.isNotBlank(),
                                    onClick = {
                                        val targetAgentId = renameAgentId
                                        val targetSessionId = renameSessionId
                                        if (targetAgentId != null && targetSessionId != null) {
                                            onIntent(ChatIntent.RenameSession(targetAgentId, targetSessionId, renameDraft))
                                        }
                                        renameDraft = ""
                                        renameAgentId = null
                                        renameSessionId = null
                                    }
                                ) {
                                    Text("Save title")
                                }
                            }
                        }
                        Text(
                            text = "Capabilities and sub-agents stay visible in the Agents tab.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            uiState.pendingActionApproval?.let { pending ->
                AlertDialog(
                    onDismissRequest = { onIntent(ChatIntent.RejectPendingAction) },
                    title = { Text("Approve action?") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
                            Text("Agent requests permission before running this action.")
                            Text(
                                text = "Action: ${pending.action}",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = pending.payload.toApprovalPreview(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    },
                    confirmButton = {
                        Button(onClick = { onIntent(ChatIntent.ApprovePendingAction) }) {
                            Text("Approve")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { onIntent(ChatIntent.RejectPendingAction) }) {
                            Text("Reject")
                        }
                    }
                )
            }
            if (deleteSessionId != null) {
                AlertDialog(
                    onDismissRequest = {
                        deleteAgentId = null
                        deleteSessionId = null
                        deleteSessionTitle = ""
                    },
                    title = { Text("Delete conversation?") },
                    text = {
                        Text("Delete '$deleteSessionTitle' from this device. Messages and thoughts in this conversation will be removed.")
                    },
                    confirmButton = {
                        Button(onClick = {
                            val targetAgentId = deleteAgentId
                            val targetSessionId = deleteSessionId
                            if (targetAgentId != null && targetSessionId != null) {
                                onIntent(ChatIntent.DeleteSession(targetAgentId, targetSessionId))
                            }
                            deleteAgentId = null
                            deleteSessionId = null
                            deleteSessionTitle = ""
                            detailsOpen = false
                        }) {
                            Text("Delete")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {
                            deleteAgentId = null
                            deleteSessionId = null
                            deleteSessionTitle = ""
                        }) {
                            Text("Cancel")
                        }
                    }
                )
            }
            if (commandPaletteOpen) {
                CommandPaletteDialog(
                    commands = uiState.activeAgentCommands,
                    onDismiss = { commandPaletteOpen = false },
                    onRunCommand = { command, args, rawText ->
                        onIntent(ChatIntent.ExecuteSlashCommand(rawText, command, args))
                    }
                )
            }
            if (pickerOpen) {
                val tokens = LocalHermesTokens.current
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.52f))
                        .clickable { pickerOpen = false }
                )
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.lg)
                        .clip(tokens.radius.largeShape),
                    color = tokens.surfaces.panel.copy(alpha = 0.98f),
                    border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default),
                    shape = tokens.radius.largeShape
                ) {
                    Column(
                        modifier = Modifier.padding(tokens.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
                    ) {
                        Text(
                            text = "Choose agent",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Switch only between connected agents discovered from your gateway or added with a per-agent endpoint.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        AgentProfileSelector(
                            agents = agents,
                            selectedAgentId = uiState.activeAgentId,
                            onAgentSelected = { agentId ->
                                pickerOpen = false
                                onIntent(ChatIntent.SwitchAgent(agentId))
                            },
                            showHeader = false
                        )
                    }
                }
            }
        }
    )
}

private fun Map<String, String>.toApprovalPreview(): String {
    if (isEmpty()) return "No payload fields."
    return entries.sortedBy { it.key }.joinToString("\n") { (key, value) ->
        val safeValue = if (key.contains("key", ignoreCase = true) ||
            key.contains("token", ignoreCase = true) ||
            key.contains("secret", ignoreCase = true)
        ) {
            "[redacted]"
        } else {
            value.take(120)
        }
        "$key: $safeValue"
    }
}

private fun String.stableUiSuffix(): String =
    hashCode().toUInt().toString(16).take(8)

private fun AgentEntity.dynamicSubtitle(): String {
    description.trim().takeIf { it.isNotBlank() }?.let { return it }
    val capabilitySummary = capabilities
        .split(',')
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .take(3)
        .joinToString(" • ") { capability -> capability.replaceFirstChar { it.uppercase() } }
    return capabilitySummary.ifBlank { "Connected agent" }
}

