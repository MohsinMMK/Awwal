package com.universal.messenger.ui.preview

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.RunPhaseUi
import com.universal.messenger.model.RunStepUi
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.ui.chat.ChatMessageAuthor
import com.universal.messenger.ui.chat.ChatMessageUi
import com.universal.messenger.ui.chat.ChatShell
import com.universal.messenger.ui.sdui.SduiMockPayloads
import kotlinx.serialization.json.JsonObject

object HermesPreviewFixtures {
    val normalMessages: List<ChatMessageUi> = listOf(
        ChatMessageUi(
            id = "user-flight-request",
            author = ChatMessageAuthor.User,
            text = "Can you find me a non-stop flight from JFK to LAX tomorrow afternoon?",
            timestamp = "13:40"
        ),
        ChatMessageUi(
            id = "assistant-flight-summary",
            author = ChatMessageAuthor.Assistant,
            text = "I found a direct option matching your timeline and preferences.",
            timestamp = "13:41"
        )
    )

    val emptyMessages: List<ChatMessageUi> = emptyList()

    val streamingMessages: List<ChatMessageUi> = listOf(
        ChatMessageUi(
            id = "user-streaming-preview",
            author = ChatMessageAuthor.User,
            text = "Compare flight options and show fastest choice.",
            timestamp = "13:40"
        )
    )

    val codeBlockMessages: List<ChatMessageUi> = listOf(
        ChatMessageUi(
            id = "user-code-preview",
            author = ChatMessageAuthor.User,
            text = "Show me the Kotlin send handler.",
            timestamp = "14:02"
        ),
        ChatMessageUi(
            id = "assistant-code-preview",
            author = ChatMessageAuthor.Assistant,
            text = "Use a closed code fence so copy appears:\n```kotlin\nfun send(prompt: String) {\n    check(prompt.isNotBlank())\n}\n```\nThen keep normal explanation below it.",
            timestamp = "14:03",
            authorLabel = "Hermes"
        )
    )

    val retryQueueMessages: List<ChatMessageUi> = listOf(
        ChatMessageUi(
            id = "queued-user-preview",
            author = ChatMessageAuthor.User,
            text = "Send when the gateway returns.",
            timestamp = "10:25",
            deliveryStatus = "queued",
            retryCount = 1,
            messageId = 101
        ),
        ChatMessageUi(
            id = "failed-user-preview",
            author = ChatMessageAuthor.User,
            text = "Retry this failed command.",
            timestamp = "10:26",
            showAuthorLabel = false,
            deliveryStatus = "failed",
            retryCount = 2,
            messageId = 102
        )
    )

    val errorMessages: List<ChatMessageUi> = listOf(
        ChatMessageUi(
            id = "user-error-preview",
            author = ChatMessageAuthor.User,
            text = "Check workspace and book hold.",
            timestamp = "10:12"
        )
    )

    val baseThoughts: List<ThoughtFramePayload> = listOf(
        ThoughtFramePayload(
            state = "SUCCESS",
            activity = "Parsing request",
            thought = "Detected travel, calendar, and inbox constraints from mock prompt.",
            connector = "local_parser"
        ),
        ThoughtFramePayload(
            state = "SUCCESS",
            activity = "Checking calendar window",
            thought = "Compared requested departure window with local preview events.",
            connector = "calendar_mock"
        ),
        ThoughtFramePayload(
            state = "RUNNING",
            activity = "Ranking options",
            thought = "Sorting direct flights by arrival, duration, and budget fit.",
            connector = "travel_mock"
        )
    )

    val loadingState: StreamingState = StreamingState.Loading

    val activeStreamingState: StreamingState = StreamingState.Streaming(
        text = "Checking live availability, calendar fit, and policy-safe mock actions"
    )

    val errorState: StreamingState = StreamingState.Error(
        message = "Gateway unavailable in local prototype.",
        text = "I found two likely options before stream paused."
    )

    val mockOfflineState = OfflineModeState(
        enabled = true,
        label = "Mock mode",
        detail = "Local preview data. No backend, OAuth, upload, or OCR service required."
    )

    val onlineState = OfflineModeState(
        enabled = false,
        label = "Online mock disabled",
        detail = "Preview surface showing hidden offline banner state."
    )

    val noAgentState = NoAgentSelectedState()

    val cardPayloads: List<JsonObject> = listOf(
        SduiMockPayloads.itineraryCard(),
        SduiMockPayloads.expenseChartCard()
    )
}

@Composable
fun HermesPreviewChatShell(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    messages: List<ChatMessageUi> = HermesPreviewFixtures.normalMessages,
    streamingState: StreamingState = StreamingState.Idle,
    thoughts: List<ThoughtFramePayload> = HermesPreviewFixtures.baseThoughts,
    offlineModeState: OfflineModeState = HermesPreviewFixtures.mockOfflineState,
    noAgentSelectedState: NoAgentSelectedState? = null,
    queuedRetryCount: Int = 0,
    failedRetryCount: Int = 0
) {
    val runActivity = thoughts.takeIf { it.isNotEmpty() }?.let { activity ->
        val latest = activity.last()
        RunActivityUiState(
            stableId = latest.runId ?: "preview-run",
            messageId = messages.lastOrNull { it.author == ChatMessageAuthor.User }?.messageId ?: 0,
            phase = when (latest.state) {
                "SUCCESS" -> RunPhaseUi.COMPLETED
                "FAILED" -> RunPhaseUi.FAILED
                "CANCELLED" -> RunPhaseUi.STOPPED
                "WAITING_APPROVAL" -> RunPhaseUi.WAITING_APPROVAL
                else -> RunPhaseUi.RUNNING
            },
            headline = latest.activity,
            startedAt = activity.firstNotNullOfOrNull { it.timestampMillis } ?: 0L,
            updatedAt = latest.timestampMillis ?: 0L,
            completedAt = latest.timestampMillis.takeIf { latest.state in setOf("SUCCESS", "FAILED", "CANCELLED") },
            steps = activity.mapIndexed { index, step ->
                RunStepUi(
                    stableId = step.eventId ?: "preview-step-$index",
                    label = step.activity,
                    detail = step.thought,
                    connector = step.connector,
                    category = step.category,
                    toolName = step.toolName,
                    state = step.state,
                    timestampMillis = step.timestampMillis,
                    durationMs = step.durationMs
                )
            }
        )
    }
    ChatShell(
        activeAgentName = if (noAgentSelectedState == null) "Hermes" else "No agent",
        messages = messages,
        streamingState = streamingState,
        listState = listState,
        modifier = modifier,
        inputPlaceholder = if (noAgentSelectedState == null) "Message Hermes..." else "Choose agent first...",
        runActivity = runActivity,
        offlineModeState = offlineModeState,
        noAgentSelectedState = noAgentSelectedState,
    )
}
