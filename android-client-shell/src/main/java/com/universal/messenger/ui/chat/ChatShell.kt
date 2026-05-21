package com.universal.messenger.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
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
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

@Composable
fun ChatShell(
    activeAgentName: String,
    messages: List<ChatMessageUi>,
    listState: LazyListState,
    timelineItems: List<ChatTimelineItem> = messages.toBubbleTimelineItems(),
    modifier: Modifier = Modifier,
    inputPlaceholder: String = "Message Agent...",
    flightPayload: JsonObject? = null,
    cardPayloads: List<JsonObject> = emptyList(),
    fileOcrPayload: JsonObject? = null,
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
    onUiAction: (action: String, payload: Map<String, String>) -> Unit = { _, _ -> },
    overlay: @Composable (PaddingValues) -> Unit = {},
    timelineItem: @Composable (content: @Composable () -> Unit) -> Unit = { content -> content() }
) {
    val tokens = HermesDarkTokens
    val inputStreaming = isStreaming || streamingState.isActive()
    val isScrolled by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }
    val lastVisibleIndex by remember(listState) {
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
    }
    val lastItemIndex by remember(listState) {
        derivedStateOf { listState.layoutInfo.totalItemsCount.minus(1).coerceAtLeast(0) }
    }
    val isNearBottom by remember(listState) {
        derivedStateOf { lastItemIndex == 0 || lastVisibleIndex >= lastItemIndex - 1 }
    }
    val showReturnToBottom by remember(listState) {
        derivedStateOf { lastItemIndex > 0 && !isNearBottom }
    }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(messages.size, flightPayload, cardPayloads.size, fileOcrPayload, thoughts.size, inputStreaming, lastItemIndex) {
        if (isNearBottom && lastItemIndex > 0) {
            listState.animateScrollToItem(lastItemIndex)
        }
    }

    Scaffold(
        topBar = {
            ChatHeader(
                activeAgentName = activeAgentName,
                isScrolled = isScrolled,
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
                timelineItems = timelineItems,
                flightPayload = flightPayload,
                cardPayloads = cardPayloads,
                fileOcrPayload = fileOcrPayload,
                thoughts = thoughts,
                streamingState = streamingState,
                offlineModeState = offlineModeState,
                noAgentSelectedState = noAgentSelectedState,
                thoughtDisplayMode = thoughtDisplayMode,
                onThoughtDisplayModeChange = onThoughtDisplayModeChange,
                onUiAction = onUiAction,
                timelineItem = timelineItem
            )
            AnimatedVisibility(
                visible = showReturnToBottom,
                enter = fadeIn(
                    animationSpec = tween(tokens.motion.standard, easing = LinearOutSlowInEasing)
                ) + scaleIn(
                    initialScale = 0.92f,
                    animationSpec = tween(tokens.motion.standard, easing = LinearOutSlowInEasing)
                ),
                exit = fadeOut(animationSpec = tween(tokens.motion.quick)) +
                    scaleOut(animationSpec = tween(tokens.motion.quick)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(tokens.spacing.lg)
                    .navigationBarsPadding()
            ) {
                FloatingActionButton(
                    onClick = {
                        coroutineScope.launch {
                            listState.animateScrollToItem(lastItemIndex)
                        }
                    },
                    containerColor = tokens.surfaces.panelRaised,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(tokens.spacing.xxl)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Return to latest message"
                    )
                }
            }
            overlay(innerPadding)
        }
    }
}
