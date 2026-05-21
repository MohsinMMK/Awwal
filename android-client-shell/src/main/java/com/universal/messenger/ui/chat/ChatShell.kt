package com.universal.messenger.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.model.ThoughtFramePayload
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
    thoughtDisplayMode: ThoughtDisplayMode = ThoughtDisplayMode.LivePipeline,
    onThoughtDisplayModeChange: (ThoughtDisplayMode) -> Unit = {},
    onAgentClick: () -> Unit = {},
    onAttachClick: () -> Unit = {},
    onSendClick: () -> Unit = {},
    overlay: @Composable (PaddingValues) -> Unit = {},
    timelineItem: @Composable (content: @Composable () -> Unit) -> Unit = { content -> content() }
) {
    val tokens = HermesDarkTokens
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
                onAttachClick = onAttachClick,
                onSendClick = onSendClick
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
                thoughtDisplayMode = thoughtDisplayMode,
                onThoughtDisplayModeChange = onThoughtDisplayModeChange,
                timelineItem = timelineItem
            )
            overlay(innerPadding)
        }
    }
}
