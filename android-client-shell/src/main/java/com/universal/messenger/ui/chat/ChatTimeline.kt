package com.universal.messenger.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.RunPhaseUi
import com.universal.messenger.model.isActive
import com.universal.messenger.model.visibleText
import com.universal.messenger.ui.RunActivityRow
import com.universal.messenger.ui.GenerativeUiRenderer
import com.universal.messenger.ui.states.NoAgentSelectedPlaceholder
import com.universal.messenger.ui.states.OfflineModeBanner
import com.universal.messenger.ui.motion.HermesTimelineMotionItem
import com.universal.messenger.ui.theme.LocalHermesTokens
import kotlinx.serialization.json.JsonObject

@Composable
fun ChatTimeline(
    messages: List<ChatMessageUi>,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    timelineItems: List<ChatTimelineItem> = messages.toBubbleTimelineItems(),
    flightPayload: JsonObject? = null,
    cardPayloads: List<JsonObject> = emptyList(),
    fileOcrPayload: JsonObject? = null,
    runActivity: RunActivityUiState? = null,
    isRunPolling: Boolean = false,
    streamingState: StreamingState = StreamingState.Idle,
    offlineModeState: OfflineModeState = OfflineModeState(),
    noAgentSelectedState: NoAgentSelectedState? = null,
    onChooseAgent: () -> Unit = {},
    onSuggestionClick: (String) -> Unit = {},
    onUiAction: (action: String, payload: Map<String, String>) -> Unit = { _, _ -> },
    onRetryMessage: ((Int) -> Unit)? = null,
    onRetryRun: ((Int) -> Unit)? = null,
    onCheckRun: ((Int) -> Unit)? = null,
    onDeleteMessage: ((Int) -> Unit)? = null,
    onCopied: (() -> Unit)? = null,
    assistantDisplayName: String = "Assistant",
    timelineItem: @Composable (content: @Composable () -> Unit) -> Unit = { content -> content() }
) {
    val tokens = LocalHermesTokens.current
    val restoredPartialResponse = runActivity
        ?.takeIf { it.phase in setOf(RunPhaseUi.RECONNECTING, RunPhaseUi.FAILED, RunPhaseUi.STOPPED) }
        ?.partialResponse
        ?.takeIf { partial -> !timelineItems.hasAssistantResponseAfterPrompt(runActivity.messageId, partial) }
        .orEmpty()
    val responseText = streamingState.visibleText().ifBlank { restoredPartialResponse }
    val showsTransientResponse = shouldRenderTransientResponse(streamingState, restoredPartialResponse)
    val historyItems = timelineItems.withRunActivity(runActivity)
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
            item(key = "offline-mode") {
                timelineItem { OfflineModeBanner(state = offlineModeState) }
            }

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
                    key = { it.id }
                ) { item ->
                    timelineItem {
                        when (item) {
                            is ChatTimelineItem.Bubble -> ChatBubble(
                                message = item.message,
                                onRetryMessage = onRetryMessage,
                                onDeleteMessage = onDeleteMessage,
                                onCopied = onCopied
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
                                }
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
                item(key = streamingBubble.id) {
                    ChatBubble(
                        message = streamingBubble.message,
                        onRetryMessage = onRetryMessage,
                        onDeleteMessage = onDeleteMessage,
                        onCopied = onCopied
                    )
                }
            }

            val timelineCards = buildList {
                flightPayload?.let { add(it) }
                addAll(cardPayloads)
            }
            itemsIndexed(
                items = timelineCards,
                key = { index, schema -> "sdui-card-$index-${schema.hashCode()}" }
            ) { _, schema ->
                timelineItem {
                    GenerativeUiRenderer(
                        schema = schema,
                        onActionClick = onUiAction
                    )
                }
            }

            fileOcrPayload?.let { schema ->
                item(key = "file-ocr-card") {
                    timelineItem {
                        GenerativeUiRenderer(
                            schema = schema,
                            onActionClick = onUiAction
                        )
                    }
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
    val tokens = LocalHermesTokens.current
    Surface(
        color = tokens.surfaces.panelRaised,
        shape = tokens.radius.pillShape,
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
                    imageVector = Icons.Default.Terminal,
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
