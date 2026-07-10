package com.universal.messenger.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.model.isActive
import com.universal.messenger.ui.states.RetryQueueBanner
import com.universal.messenger.ui.theme.LocalHermesTokens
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
    onStopStreaming: () -> Unit = {},
    onVoiceMockClick: (() -> Unit)? = null,
    onUiAction: (action: String, payload: Map<String, String>) -> Unit = { _, _ -> },
    onRetryMessage: ((Int) -> Unit)? = null,
    onRetryFailedMessages: (() -> Unit)? = null,
    queuedRetryCount: Int = 0,
    failedRetryCount: Int = 0,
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
    val nearBottomThresholdPx = with(LocalDensity.current) { 100.dp.roundToPx() }
    val lastItemIndex by remember(listState) {
        derivedStateOf { listState.layoutInfo.totalItemsCount.minus(1).coerceAtLeast(0) }
    }
    val isNearBottom by remember(listState, nearBottomThresholdPx) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            if (lastItemIndex == 0) {
                true
            } else {
                val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()
                lastVisibleItem != null &&
                    lastVisibleItem.index >= lastItemIndex - 1 &&
                    (layoutInfo.viewportEndOffset - (lastVisibleItem.offset + lastVisibleItem.size)) <= nearBottomThresholdPx
            }
        }
    }
    val showReturnToBottom by remember(listState) {
        derivedStateOf { lastItemIndex > 0 && !isNearBottom }
    }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    fun showChatFeedback(message: String) {
        coroutineScope.launch { snackbarHostState.showSnackbar(message) }
    }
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
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if ((queuedRetryCount + failedRetryCount) > 0 && onRetryFailedMessages != null) {
                        RetryQueueBanner(
                            queuedCount = queuedRetryCount,
                            failedCount = failedRetryCount,
                            onRetryAll = {
                                onRetryFailedMessages()
                                showChatFeedback("Retrying queued messages")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 720.dp)
                                .padding(horizontal = tokens.spacing.md, vertical = tokens.spacing.xs)
                        )
                    }
                    ChatInputAnchor(
                        placeholder = inputPlaceholder,
                        attachments = attachments,
                        isStreaming = inputStreaming,
                        onAttachClick = onAttachClick,
                        onPickPhoto = onPickPhoto,
                        onPickDocument = onPickDocument,
                        onRemoveAttachment = onRemoveAttachment,
                        onSendClick = onSend,
                        onStopClick = onStopStreaming,
                        onVoiceMockClick = onVoiceMockClick,
                        commands = commands,
                        statusText = activitySummary,
                        initialText = composerInitialText,
                        agentName = activeAgentName
                    )
                }
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = Color.Transparent,
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(modifier = Modifier.fillMaxSize().widthIn(max = 720.dp)) {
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
                        onChooseAgent = onAgentClick,
                        onSuggestionClick = { suggestion ->
                            onSend(suggestion, emptyList(), null)
                        },
                        thoughtDisplayMode = thoughtDisplayMode,
                        onThoughtDisplayModeChange = onThoughtDisplayModeChange,
                        onUiAction = onUiAction,
                        onRetryMessage = onRetryMessage?.let { retry ->
                            { messageId: Int ->
                                retry(messageId)
                                showChatFeedback("Retrying message")
                            }
                        },
                        onRetryFailedMessages = onRetryFailedMessages,
                        onDeleteMessage = onDeleteMessage,
                        onCopied = { showChatFeedback("Copied to clipboard") },
                        assistantDisplayName = activeAgentName,
                        timelineItem = timelineItem
                    )
                    AnimatedVisibility(
                        visible = showReturnToBottom,
                        enter = fadeIn(
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
                        ) + scaleIn(
                            initialScale = 0.92f,
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                        ),
                        exit = fadeOut(
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
                        ) + scaleOut(
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(tokens.spacing.lg)
                            .navigationBarsPadding()
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(lastItemIndex)
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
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
