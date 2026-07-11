package com.universal.messenger.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.model.isActive
import com.universal.messenger.model.visibleText
import com.universal.messenger.ui.CognitivePipeline
import com.universal.messenger.ui.GenerativeUiRenderer
import com.universal.messenger.ui.states.NoAgentSelectedPlaceholder
import com.universal.messenger.ui.states.OfflineModeBanner
import com.universal.messenger.ui.motion.HermesTimelineMotionItem
import com.universal.messenger.ui.states.StreamingErrorStateCard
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
    thoughts: List<ThoughtFramePayload> = emptyList(),
    streamingState: StreamingState = StreamingState.Idle,
    offlineModeState: OfflineModeState = OfflineModeState(),
    noAgentSelectedState: NoAgentSelectedState? = null,
    onChooseAgent: () -> Unit = {},
    onSuggestionClick: (String) -> Unit = {},
    thoughtDisplayMode: ThoughtDisplayMode = ThoughtDisplayMode.LivePipeline,
    onThoughtDisplayModeChange: (ThoughtDisplayMode) -> Unit = {},
    onUiAction: (action: String, payload: Map<String, String>) -> Unit = { _, _ -> },
    onRetryMessage: ((Int) -> Unit)? = null,
    onRetryFailedMessages: (() -> Unit)? = null,
    onDeleteMessage: ((Int) -> Unit)? = null,
    onCopied: (() -> Unit)? = null,
    assistantDisplayName: String = "Assistant",
    timelineItem: @Composable (content: @Composable () -> Unit) -> Unit = { content -> content() }
) {
    val tokens = LocalHermesTokens.current
    val displayItems = if (streamingState.isActive()) {
        timelineItems + ChatTimelineItem.Bubble(
            ChatMessageUi(
                id = "streaming-assistant",
                author = ChatMessageAuthor.Assistant,
                text = streamingState.visibleText(),
                timestamp = "now",
                isStreaming = true,
                authorLabel = assistantDisplayName
            )
        )
    } else {
        timelineItems
    }
    val streamingItem = (displayItems.lastOrNull() as? ChatTimelineItem.Bubble)
        ?.takeIf { it.message.isStreaming }
    val historyItems = if (streamingItem != null) displayItems.dropLast(1) else displayItems
    val latestThoughtIsActive = thoughts.lastOrNull()?.state in setOf("RUNNING", "WAITING_APPROVAL")
    val showThoughts = when (thoughtDisplayMode) {
        ThoughtDisplayMode.Hidden -> false
        ThoughtDisplayMode.LivePipeline -> latestThoughtIsActive
        ThoughtDisplayMode.CollapsedLogs,
        ThoughtDisplayMode.FullTimeline -> thoughts.isNotEmpty()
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
                .imePadding()
                .semantics {
                    collectionInfo = CollectionInfo(rowCount = displayItems.size, columnCount = 1)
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
                            is ChatTimelineItem.SduiCard -> GenerativeUiRenderer(
                                schema = item.schema,
                                onActionClick = onUiAction
                            )
                        }
                    }
                }
            } else if (noAgentSelectedState == null && displayItems.isEmpty()) {
                item(key = "empty-timeline") {
                    timelineItem {
                        EmptyTimelinePlaceholder(onSuggestionClick = onSuggestionClick)
                    }
                }
            }

            if (noAgentSelectedState == null && showThoughts) {
                item(key = "active-thought-pipeline-${thoughts.size}-${thoughts.last().state}") {
                    CognitivePipeline(
                        thoughts = thoughts,
                        displayMode = thoughtDisplayMode
                    )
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

            if (streamingState is StreamingState.Error) {
                item(key = "streaming-error") {
                    timelineItem {
                        StreamingErrorStateCard(
                            state = streamingState,
                            onRetry = onRetryFailedMessages
                        )
                    }
                }
            }

            if (streamingState is StreamingState.Stopped) {
                item(key = "streaming-stopped") {
                    Surface(
                        color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer,
                        shape = androidx.compose.material3.MaterialTheme.shapes.extraLarge
                    ) {
                        Text(
                            text = if (streamingState.upstreamStopConfirmed) {
                                "Response stopped"
                            } else {
                                "Local stream ended; upstream stop was unavailable"
                            },
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(tokens.spacing.md)
                        )
                    }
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
