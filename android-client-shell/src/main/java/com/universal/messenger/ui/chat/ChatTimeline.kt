package com.universal.messenger.ui.chat

import androidx.compose.material3.MaterialTheme
import com.universal.messenger.ui.theme.AwwalIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.RunPhaseUi
import com.universal.messenger.model.isActive
import com.universal.messenger.model.visibleText
import com.universal.messenger.ui.RunActivityRow
import com.universal.messenger.ui.GenerativeUiRenderer
import com.universal.messenger.ui.states.NoAgentSelectedPlaceholder
import com.universal.messenger.ui.theme.LocalAwwalTokens

@Composable
fun ChatTimeline(
    messages: List<ChatMessageUi>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    timelineItems: List<ChatTimelineItem> = messages.toBubbleTimelineItems(),
    runActivity: RunActivityUiState? = null,
    isRunPolling: Boolean = false,
    streamingState: StreamingState = StreamingState.Idle,
    liveStreamConnection: com.universal.messenger.model.LiveStreamConnectionUi? = null,
    noAgentSelectedState: NoAgentSelectedState? = null,
    onChooseAgent: () -> Unit = {},
    onSuggestionClick: (String) -> Unit = {},
    onUiAction: (action: String, payload: Map<String, String>) -> Unit = { _, _ -> },
    onRetryMessage: ((Int) -> Unit)? = null,
    onRetryRun: ((Int) -> Unit)? = null,
    onCheckRun: ((Int) -> Unit)? = null,
    onDeleteMessage: ((Int) -> Unit)? = null,
    onCopied: (() -> Unit)? = null,
    onReadAloud: ((ChatMessageUi) -> Unit)? = null,
    speakingMessageId: String? = null,
    onStopReading: (() -> Unit)? = null,
    assistantDisplayName: String = "Assistant",
    onLinkOpenFailed: () -> Unit = {},
    onEditMessage: ((Int) -> Unit)? = null,
    onRegenerate: ((Int) -> Unit)? = null,
    searchHighlights: Map<String, BlockHighlights> = emptyMap(),
    timelineItem: @Composable (content: @Composable () -> Unit) -> Unit = { content -> content() }
) {
    val tokens = LocalAwwalTokens.current
    // Both scan the whole conversation, and this composable recomposes on every streamed chunk.
    val restoredPartialResponse = remember(timelineItems, runActivity) {
        runActivity
            ?.takeIf { it.phase in setOf(RunPhaseUi.RECONNECTING, RunPhaseUi.FAILED, RunPhaseUi.STOPPED) }
            ?.partialResponse
            ?.takeIf { partial -> !timelineItems.hasAssistantResponseAfterPrompt(runActivity.messageId, partial) }
            .orEmpty()
    }
    val responseText = streamingState.visibleText().ifBlank { restoredPartialResponse }
    val showsTransientResponse = shouldRenderTransientResponse(streamingState, restoredPartialResponse)
    val historyItems = remember(timelineItems, runActivity) { timelineItems.withRunActivity(runActivity) }
    val streamingItem = if (showsTransientResponse) {
        ChatTimelineItem.Bubble(
            ChatMessageUi(
                id = "streaming-assistant",
                author = ChatMessageAuthor.Assistant,
                text = responseText,
                timestamp = "now",
                isStreaming = streamingState.isActive(),
                showStreamingCursor = streamingState.isActive() &&
                    (streamingState as? StreamingState.Streaming)?.cursorVisible != false &&
                    runActivity?.phase != RunPhaseUi.RECONNECTING,
                authorLabel = assistantDisplayName
            )
        )
    } else {
        null
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag(ChatTestTags.Timeline)
                .semantics {
                    collectionInfo = CollectionInfo(
                        rowCount = historyItems.size + if (streamingItem != null) 1 else 0,
                        columnCount = 1
                    )
                },
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.md),
            contentPadding = PaddingValues(
                start = tokens.spacing.md,
                top = tokens.spacing.sm,
                end = tokens.spacing.md,
                bottom = tokens.spacing.xxl
            )
        ) {
            // Stable empty slot (index 0) kept for TIMELINE_LEADING_SLOTS. The connection banner
            // itself is pinned above the list in ChatShell: as a lazy item it was scrolled out of
            // the viewport (and never composed) in any conversation longer than one screen.
            item(key = "connection-banner", contentType = "connection-banner") { }

            if (noAgentSelectedState != null) {
                item(key = "no-agent-selected") {
                    timelineItem {
                        NoAgentSelectedPlaceholder(
                            state = noAgentSelectedState,
                            onChooseAgent = onChooseAgent
                        )
                    }
                }
            }

            if (noAgentSelectedState == null && historyItems.isNotEmpty()) {
                items(
                    items = historyItems,
                    key = { it.id },
                    contentType = { it::class }
                ) { item ->
                    timelineItem {
                        when (item) {
                            is ChatTimelineItem.Bubble -> ChatBubble(
                                message = item.message,
                                onRetryMessage = onRetryMessage,
                                onDeleteMessage = onDeleteMessage,
                                onCopied = onCopied,
                                onReadAloud = onReadAloud,
                                speakingMessageId = speakingMessageId,
                                onStopReading = onStopReading,
                                onLinkOpenFailed = onLinkOpenFailed,
                                onEditMessage = onEditMessage,
                                onRegenerate = onRegenerate,
                                highlights = searchHighlights[item.message.id]
                            )
                            is ChatTimelineItem.CommandEvent -> CommandEventRow(text = item.text)
                            is ChatTimelineItem.RunActivity -> RunActivityRow(
                                activity = item.activity,
                                hasVisibleReply = responseText.isNotBlank(),
                                isPolling = isRunPolling,
                                onRetry = onRetryRun?.let { retry ->
                                    { retry(item.activity.messageId) }
                                },
                                onCheckRun = onCheckRun?.let { check ->
                                    { check(item.activity.messageId) }
                                },
                                liveConnection = liveStreamConnection
                            )
                            is ChatTimelineItem.SduiCard -> GenerativeUiRenderer(
                                schema = item.schema,
                                onActionClick = onUiAction
                            )
                        }
                    }
                }
            } else if (noAgentSelectedState == null && historyItems.isEmpty() && streamingItem == null) {
                item(key = "empty-timeline") {
                    timelineItem {
                        EmptyTimelinePlaceholder(onSuggestionClick = onSuggestionClick)
                    }
                }
            }

            streamingItem?.let { streamingBubble ->
                item(key = streamingBubble.id, contentType = ChatTimelineItem.Bubble::class) {
                    ChatBubble(
                        message = streamingBubble.message,
                        onRetryMessage = onRetryMessage,
                        onDeleteMessage = onDeleteMessage,
                        onCopied = onCopied,
                        onReadAloud = onReadAloud,
                        speakingMessageId = speakingMessageId,
                        onStopReading = onStopReading,
                        onLinkOpenFailed = onLinkOpenFailed
                    )
                }
            }

        }
    }
}

internal fun shouldRenderTransientResponse(
    streamingState: StreamingState,
    restoredPartialResponse: String = ""
): Boolean =
    (streamingState.visibleText().isNotBlank() || restoredPartialResponse.isNotBlank()) &&
        (restoredPartialResponse.isNotBlank() || streamingState.isActive() ||
            streamingState is StreamingState.Error ||
            streamingState is StreamingState.Stopped)

internal fun List<ChatTimelineItem>.hasAssistantResponseAfterPrompt(
    messageId: Int,
    responseText: String
): Boolean {
    val promptIndex = indexOfLast { item ->
        item is ChatTimelineItem.Bubble &&
            item.message.author == ChatMessageAuthor.User &&
            item.message.messageId == messageId
    }
    if (promptIndex < 0) return false
    return drop(promptIndex + 1).any { item ->
        item is ChatTimelineItem.Bubble &&
            item.message.author == ChatMessageAuthor.Assistant &&
            item.message.text == responseText
    }
}

internal fun List<ChatTimelineItem>.withRunActivity(
    activity: RunActivityUiState?
): List<ChatTimelineItem> {
    activity ?: return this
    val runItem = ChatTimelineItem.RunActivity(activity)
    val promptIndex = indexOfLast { item ->
        item is ChatTimelineItem.Bubble &&
            item.message.author == ChatMessageAuthor.User &&
            item.message.messageId == activity.messageId
    }
    return if (promptIndex >= 0) {
        toMutableList().apply { add(promptIndex + 1, runItem) }
    } else {
        this + runItem
    }
}

@Composable
private fun CommandEventRow(text: String) {
    val tokens = LocalAwwalTokens.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = CircleShape,
        tonalElevation = 0.dp
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(horizontal = tokens.spacing.md, vertical = tokens.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = androidx.compose.material3.MaterialTheme.colorScheme.secondaryContainer,
                shape = CircleShape
            ) {
                Icon(
                    imageVector = AwwalIcons.Terminal,
                    contentDescription = null,
                    tint = androidx.compose.material3.MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(tokens.spacing.xxs)
                )
            }
            Text(
                text = "Command $text",
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
