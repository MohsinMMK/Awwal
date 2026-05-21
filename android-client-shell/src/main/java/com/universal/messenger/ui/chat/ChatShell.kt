package com.universal.messenger.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.model.isActive
import com.universal.messenger.ui.theme.HermesDarkTokens
import kotlinx.serialization.json.JsonObject

@Composable
fun ChatShell(
    activeAgentName: String,
    messages: List<ChatMessageUi>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    inputPlaceholder: String = "Message Agent...",
    flightPayload: JsonObject? = null,
    thoughts: List<ThoughtFramePayload> = emptyList(),
    attachments: List<InputAttachment> = emptyList(),
    isStreaming: Boolean = false,
    streamingState: StreamingState = StreamingState.Idle,
    offlineModeState: OfflineModeState = OfflineModeState(),
    noAgentSelectedState: NoAgentSelectedState? = null,
    thoughtDisplayMode: ThoughtDisplayMode = ThoughtDisplayMode.LivePipeline,
    onThoughtDisplayModeChange: (ThoughtDisplayMode) -> Unit = {},
    onAgentClick: () -> Unit = {},
    onAttachClick: () -> Unit = {},
    onRemoveAttachment: (InputAttachment) -> Unit = {},
    onSend: (String, List<InputAttachment>, InputCommandChip?) -> Unit = { _, _, _ -> },
    onVoiceMockClick: () -> Unit = {},
    overlay: @Composable (PaddingValues) -> Unit = {},
    timelineItem: @Composable (content: @Composable () -> Unit) -> Unit = { content -> content() }
) {
    val tokens = HermesDarkTokens
    val inputStreaming = isStreaming || streamingState.isActive()
    Scaffold(
        topBar = {
            ChatHeader(
                activeAgentName = activeAgentName,
                onAgentClick = onAgentClick
            )
        },
        bottomBar = {
            ChatInputAnchor(
                placeholder = inputPlaceholder,
                attachments = attachments,
                isStreaming = inputStreaming,
                onAttachClick = onAttachClick,
                onRemoveAttachment = onRemoveAttachment,
                onSendClick = onSend,
                onVoiceMockClick = onVoiceMockClick
            )
        },
        containerColor = tokens.surfaces.app,
        modifier = modifier
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            ChatTimeline(
                messages = messages,
                listState = listState,
                flightPayload = flightPayload,
                thoughts = thoughts,
                streamingState = streamingState,
                offlineModeState = offlineModeState,
                noAgentSelectedState = noAgentSelectedState,
                thoughtDisplayMode = thoughtDisplayMode,
                onThoughtDisplayModeChange = onThoughtDisplayModeChange,
                timelineItem = timelineItem
            )
            overlay(innerPadding)
        }
    }
}
