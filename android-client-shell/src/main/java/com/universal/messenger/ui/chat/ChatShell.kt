package com.universal.messenger.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.model.isActive
import com.universal.messenger.ui.states.ChatRecoverySurface
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesScreenBackdrop
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.json.JsonObject

private data class TimelineLayoutSnapshot(
    val viewportHeight: Int,
    val totalItems: Int,
    val lastVisibleIndex: Int,
    val lastVisibleBottom: Int
)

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
    chatError: String? = null,
    offlineModeState: OfflineModeState = OfflineModeState(),
    noAgentSelectedState: NoAgentSelectedState? = null,
    thoughtDisplayMode: ThoughtDisplayMode = ThoughtDisplayMode.LivePipeline,
    onThoughtDisplayModeChange: (ThoughtDisplayMode) -> Unit = {},
    onBackClick: () -> Unit = {},
    onAgentClick: () -> Unit = {},
    onOverflowClick: () -> Unit = {},
    onAttachClick: () -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    canPickPhoto: Boolean = false,
    canPickDocument: Boolean = false,
    composerEnabled: Boolean = true,
    draftKey: String = "default",
    composerText: String = "",
    onComposerTextChange: (String) -> Unit = {},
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
    val lastItemIndex by remember(listState) {
        derivedStateOf { listState.layoutInfo.totalItemsCount.minus(1).coerceAtLeast(0) }
    }
    val hasTimelineContent = timelineItems.isNotEmpty() ||
        flightPayload != null ||
        cardPayloads.isNotEmpty() ||
        fileOcrPayload != null ||
        thoughts.isNotEmpty() ||
        inputStreaming ||
        streamingState is StreamingState.Error ||
        streamingState is StreamingState.Stopped
    val showReturnToBottom by remember(listState, hasTimelineContent) {
        derivedStateOf { hasTimelineContent && listState.canScrollForward }
    }
    var followLatest by remember(listState, draftKey) { mutableStateOf(true) }
    var automaticScrollInProgress by remember(listState, draftKey) { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    fun showChatFeedback(message: String) {
        coroutineScope.launch { snackbarHostState.showSnackbar(message) }
    }

    suspend fun scrollToAbsoluteEnd(animated: Boolean) {
        withFrameNanos { }
        val targetIndex = listState.layoutInfo.totalItemsCount - 1
        if (targetIndex < 0 || !listState.canScrollForward) return

        automaticScrollInProgress = true
        try {
            var target = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
            if (target == null) {
                if (animated) {
                    listState.animateScrollToItem(targetIndex)
                } else {
                    listState.scrollToItem(targetIndex)
                }
                withFrameNanos { }
                target = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
            }
            target?.let { item ->
                val layoutInfo = listState.layoutInfo
                val remaining = (item.offset + item.size) - layoutInfo.viewportEndOffset +
                    layoutInfo.afterContentPadding
                if (remaining > 0) {
                    if (animated) {
                        listState.animateScrollBy(remaining.toFloat())
                    } else {
                        listState.scrollBy(remaining.toFloat())
                    }
                }
            }
            if (listState.canScrollForward) {
                val finalViewport = listState.layoutInfo.viewportSize.height.coerceAtLeast(1)
                if (animated) {
                    listState.animateScrollBy(finalViewport.toFloat())
                } else {
                    listState.scrollBy(finalViewport.toFloat())
                }
            }
        } finally {
            automaticScrollInProgress = false
            if (!listState.canScrollForward) followLatest = true
        }
    }

    LaunchedEffect(chatError, streamingState::class) {
        if (streamingState !is StreamingState.Error) {
            chatError?.takeIf { it.isNotBlank() }?.let { snackbarHostState.showSnackbar(it) }
        }
    }
    LaunchedEffect(listState, draftKey) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (isScrolling, canScrollForward) ->
                if (!automaticScrollInProgress && isScrolling) {
                    followLatest = !canScrollForward
                } else if (!isScrolling && !canScrollForward) {
                    followLatest = true
                }
            }
    }
    LaunchedEffect(draftKey) {
        followLatest = true
        if (hasTimelineContent) scrollToAbsoluteEnd(animated = false)
    }
    LaunchedEffect(listState, draftKey, hasTimelineContent) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            TimelineLayoutSnapshot(
                viewportHeight = info.viewportSize.height,
                totalItems = info.totalItemsCount,
                lastVisibleIndex = last?.index ?: -1,
                lastVisibleBottom = last?.let { it.offset + it.size } ?: 0
            )
        }
            .distinctUntilChanged()
            .conflate()
            .collectLatest {
                delay(100)
                if (
                    followLatest &&
                    hasTimelineContent &&
                    !automaticScrollInProgress &&
                    !listState.isScrollInProgress &&
                    listState.canScrollForward
                ) {
                    scrollToAbsoluteEnd(animated = false)
                }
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
                    onBackClick = onBackClick,
                    onAgentClick = onAgentClick,
                    onOverflowClick = onOverflowClick
                )
            },
            bottomBar = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if ((queuedRetryCount + failedRetryCount) > 0 || streamingState is StreamingState.Error) {
                        ChatRecoverySurface(
                            error = streamingState as? StreamingState.Error,
                            queuedCount = queuedRetryCount,
                            failedCount = failedRetryCount,
                            onRetry = onRetryFailedMessages?.takeIf {
                                (queuedRetryCount + failedRetryCount) > 0
                            }?.let { retry ->
                                {
                                    retry()
                                    showChatFeedback("Retrying message")
                                }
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
                        canPickPhoto = canPickPhoto,
                        canPickDocument = canPickDocument,
                        composerEnabled = composerEnabled,
                        draftKey = draftKey,
                        text = composerText,
                        onTextChange = onComposerTextChange,
                        onRemoveAttachment = onRemoveAttachment,
                        onSendClick = onSend,
                        onStopClick = onStopStreaming,
                        onVoiceMockClick = onVoiceMockClick,
                        commands = commands,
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
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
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
                            .testTag(ChatTestTags.ReturnToLatest)
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                followLatest = true
                                coroutineScope.launch {
                                    scrollToAbsoluteEnd(animated = true)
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
