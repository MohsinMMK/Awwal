package com.universal.messenger.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.model.HermesMockAttachments
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.ui.agents.AgentProfileSelector
import com.universal.messenger.ui.agents.MockAgentCatalog
import com.universal.messenger.ui.agents.toAgentPickerModel
import com.universal.messenger.ui.theme.HermesAppTokens
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatMessage
import com.universal.messenger.viewmodel.ChatUiState
import kotlinx.serialization.json.JsonObject

data class ChatShellState(
    val activeAgentName: String,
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
    val agents = availableAgents.ifEmpty { MockAgentCatalog.defaultAgents.map { it.toAgentEntityFallback() } }
    val activeAgent = agents.firstOrNull { it.agentId == activeAgentId }
    val timelineItems = messages.mapIndexed { index, message ->
        when (message) {
            is ChatMessage.User -> ChatTimelineItem.Bubble(
                ChatMessageUi(
                    id = "user-$index-${message.text.stableUiSuffix()}",
                    author = ChatMessageAuthor.User,
                    text = message.text,
                    timestamp = "now"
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
    onVoiceMockClick: () -> Unit = {},
    offlineModeState: OfflineModeState = OfflineModeState(
        enabled = false,
        label = "Agent gateway",
        detail = "Streams, cards, file/OCR, and actions route through the selected connected agent."
    )
) {
    var pickerOpen by remember { mutableStateOf(false) }
    var detailsOpen by remember { mutableStateOf(false) }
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
            .ifEmpty { MockAgentCatalog.defaultAgents }
    }
    val localAttachments = remember(uiState.activeAgentId, uiState.activeSessionId) {
        mutableStateListOf<InputAttachment>().apply { addAll(attachments) }
    }
    var nextMockAttachmentIndex by remember(uiState.activeAgentId, uiState.activeSessionId) {
        mutableStateOf(localAttachments.size)
    }

    ChatShell(
        activeAgentName = shellState.activeAgentName,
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
        onAttachClick = {
            val next = HermesMockAttachments[nextMockAttachmentIndex % HermesMockAttachments.size]
            if (localAttachments.none { it.id == next.id }) localAttachments.add(next)
            nextMockAttachmentIndex++
            onAttachClick()
        },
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
        onUiAction = { action, payload -> onIntent(ChatIntent.ExecuteUiAction(action, payload)) },
        overlay = { _: PaddingValues ->
            if (detailsOpen) {
                val tokens = HermesAppTokens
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
                        Text(
                            text = "Sessions",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                        uiState.availableSessions.forEach { session ->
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
                                        text = session.title,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = session.summary,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                        AssistChip(
                            onClick = {
                                detailsOpen = false
                                onIntent(ChatIntent.StartNewSession(uiState.activeAgentId))
                            },
                            label = { Text("Start new session") }
                        )
                        Text(
                            text = "Capabilities and sub-agents stay visible in the Agents tab.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (pickerOpen) {
                val tokens = HermesAppTokens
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
                            text = "Switch between Hermes, OpenClaw, and Aether without losing timeline context.",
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

private fun String.stableUiSuffix(): String =
    hashCode().toUInt().toString(16).take(8)

private fun com.universal.messenger.ui.agents.AgentPickerModel.toAgentEntityFallback(): AgentEntity = AgentEntity(
    agentId = agentId,
    name = name,
    avatarUrl = "",
    description = description,
    endpoint = ""
)
