package com.universal.messenger.ui.chat

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.model.HermesMockAttachments
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.ui.agents.AgentProfileSelector
import com.universal.messenger.ui.agents.MockAgentCatalog
import com.universal.messenger.ui.agents.toAgentPickerModel
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatMessage
import com.universal.messenger.viewmodel.ChatUiState
import kotlinx.serialization.json.JsonObject

/**
 * Integration boundary for parallel slices.
 *
 * Ownership:
 * - ChatViewModel owns persisted messages, thoughts, streaming lifecycle, and active agent id.
 * - Compose route owns ephemeral picker/attachment controls.
 * - ChatShell owns layout, minimal-pro motion, and timeline state rendering.
 * - SDUI envelopes remain raw JsonObject at renderer boundary for gateway/mock compatibility.
 */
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
        enabled = true,
        label = "Local mock",
        detail = "Deterministic mock stream. Backend optional."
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
            is ChatMessage.AgentText -> ChatTimelineItem.Bubble(
                ChatMessageUi(
                    id = "agent-$index-${message.text.stableUiSuffix()}",
                    author = ChatMessageAuthor.Assistant,
                    text = message.text,
                    timestamp = "now"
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
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    attachments: List<InputAttachment> = emptyList(),
    onAttachClick: () -> Unit = {},
    onRemoveAttachment: (InputAttachment) -> Unit = {},
    onClearAttachments: () -> Unit = {},
    onVoiceMockClick: () -> Unit = {},
    offlineModeState: OfflineModeState = OfflineModeState(
        enabled = true,
        label = "Local mock",
        detail = "Streaming, cards, file/OCR, and actions stay usable without gateway."
    )
) {
    var pickerOpen by remember { mutableStateOf(false) }
    val shellState = uiState.toChatShellState(offlineModeState)
    val agents = uiState.availableAgents.map { it.toAgentPickerModel() }
        .ifEmpty { MockAgentCatalog.defaultAgents }
    val localAttachments = remember {
        mutableStateListOf<InputAttachment>().apply { addAll(attachments) }
    }
    var nextMockAttachmentIndex by remember { mutableStateOf(localAttachments.size) }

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
        isStreaming = uiState.isLoading,
        streamingState = uiState.streamingState,
        offlineModeState = shellState.offlineModeState,
        noAgentSelectedState = shellState.noAgentSelectedState,
        thoughtDisplayMode = uiState.thoughtDisplayMode,
        onThoughtDisplayModeChange = { onIntent(ChatIntent.SetThoughtDisplayMode(it)) },
        onAgentClick = { pickerOpen = true },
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
        onSend = { prompt: String, sentAttachments: List<InputAttachment>, _: InputCommandChip? ->
            onIntent(ChatIntent.SendMessage(prompt, sentAttachments))
            if (sentAttachments.isNotEmpty()) {
                localAttachments.removeAll { sent -> sentAttachments.any { it.id == sent.id } }
                onClearAttachments()
            }
        },
        onVoiceMockClick = onVoiceMockClick,
        onUiAction = { action, payload -> onIntent(ChatIntent.ExecuteUiAction(action, payload)) },
        overlay = { _: PaddingValues ->
            if (pickerOpen) {
                AgentProfileSelector(
                    agents = agents,
                    selectedAgentId = uiState.activeAgentId,
                    onAgentSelected = { agentId ->
                        pickerOpen = false
                        onIntent(ChatIntent.SwitchAgent(agentId))
                    }
                )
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
