package com.universal.messenger.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.model.isActive
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesInk
import com.universal.messenger.ui.theme.HermesScreenBackdrop
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

@Composable
fun ChatShell(
    activeAgentName: String,
    activeAgentSubtitle: String = "Connected agent",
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
    commands: List<InputCommandChip> = emptyList(),
    isStreaming: Boolean = false,
    streamingState: StreamingState = StreamingState.Idle,
    offlineModeState: OfflineModeState = OfflineModeState(),
    noAgentSelectedState: NoAgentSelectedState? = null,
    thoughtDisplayMode: ThoughtDisplayMode = ThoughtDisplayMode.LivePipeline,
    onThoughtDisplayModeChange: (ThoughtDisplayMode) -> Unit = {},
    onBackClick: () -> Unit = {},
    onAgentClick: () -> Unit = {},
    onOverflowClick: () -> Unit = {},
    onCommandPaletteClick: (() -> Unit)? = null,
    onAttachClick: () -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    onRemoveAttachment: (InputAttachment) -> Unit = {},
    onSend: (String, List<InputAttachment>, InputCommandChip?) -> Unit = { _, _, _ -> },
    onVoiceMockClick: (() -> Unit)? = null,
    onUiAction: (action: String, payload: Map<String, String>) -> Unit = { _, _ -> },
    onRetryMessage: ((Int) -> Unit)? = null,
    onDeleteMessage: ((Int) -> Unit)? = null,
    composerInitialText: String = "",
    overlay: @Composable BoxScope.(PaddingValues) -> Unit = {},
    timelineItem: @Composable (content: @Composable () -> Unit) -> Unit = { content -> content() }
) {
    val tokens = LocalHermesTokens.current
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
    val latestThought = thoughts.lastOrNull()
    val activitySummary = latestThought
        ?.activity
        ?.takeIf { thoughtDisplayMode != ThoughtDisplayMode.Hidden && it.isNotBlank() }
    val isActivityActive = latestThought?.state == "RUNNING"

    LaunchedEffect(messages.size, flightPayload, cardPayloads.size, fileOcrPayload, thoughts.size, inputStreaming, lastItemIndex) {
        if (isNearBottom && lastItemIndex > 0) {
            listState.animateScrollToItem(lastItemIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.surfaces.app)
    ) {
        HermesScreenBackdrop()
        Scaffold(
            topBar = {
                ChatHeader(
                    activeAgentName = activeAgentName,
                    isScrolled = isScrolled,
                    agentSubtitle = activeAgentSubtitle,
                    activitySummary = activitySummary,
                    isActivityActive = isActivityActive,
                    onBackClick = onBackClick,
                    onAgentClick = onAgentClick,
                    onOverflowClick = onOverflowClick,
                    onCommandPaletteClick = onCommandPaletteClick
                )
            },
            bottomBar = {
                ChatInputAnchor(
                    placeholder = inputPlaceholder,
                    attachments = attachments,
                    isStreaming = inputStreaming,
                    onAttachClick = onAttachClick,
                    onPickPhoto = onPickPhoto,
                    onPickDocument = onPickDocument,
                    onRemoveAttachment = onRemoveAttachment,
                    onSendClick = onSend,
                    onVoiceMockClick = onVoiceMockClick,
                    commands = commands,
                    statusText = activitySummary,
                    initialText = composerInitialText
                )
            },
            containerColor = Color.Transparent,
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(modifier = Modifier.fillMaxSize().widthIn(max = tokens.spacing.xxl * 32)) {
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
                        onRetryMessage = onRetryMessage,
                        onDeleteMessage = onDeleteMessage,
                        assistantDisplayName = activeAgentName,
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
                            containerColor = tokens.surfaces.panel,
                            contentColor = HermesInk,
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
    }
}
