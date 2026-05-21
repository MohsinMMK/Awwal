package com.universal.messenger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.universal.messenger.model.HermesMockAttachments
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.ui.chat.ChatShell
import com.universal.messenger.ui.chat.HermesMockMessages
import com.universal.messenger.ui.theme.UniversalMessengerTheme

@Composable
fun ChatScreenPreview(
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var attachments by remember { mutableStateOf(HermesMockAttachments.take(1)) }
    var attachmentIndex by remember { mutableStateOf(1) }
    var thoughtDisplayMode by remember { mutableStateOf(ThoughtDisplayMode.LivePipeline) }

    ChatShell(
        activeAgentName = "Hermes",
        messages = HermesMockMessages,
        streamingState = StreamingState.Streaming("Checking live availability and ranking fastest options"),
        listState = listState,
        modifier = modifier,
        inputPlaceholder = "Message Hermes...",
        attachments = attachments,
        onAttachClick = {
            val next = HermesMockAttachments[attachmentIndex % HermesMockAttachments.size]
            if (attachments.none { it.id == next.id }) {
                attachments = attachments + next
            }
            attachmentIndex += 1
        },
        onRemoveAttachment = { removed ->
            attachments = attachments.filterNot { it.id == removed.id }
        },
        onSend = { _, _, _ ->
            attachments = emptyList()
        },
        onVoiceMockClick = {
            // Mock-only affordance: no microphone permission or recorder state.
        },
        thoughts = HermesMockThoughts,
        thoughtDisplayMode = thoughtDisplayMode,
        onThoughtDisplayModeChange = { thoughtDisplayMode = it },
        timelineItem = { content ->
            AnimatedTimelineItem { content() }
        }
    )
}

private val HermesMockThoughts = listOf(
    ThoughtFramePayload(
        state = "SUCCESS",
        activity = "Parsing travel request",
        thought = "Captured route, date window, and cabin preferences from user message.",
        connector = "local_parser"
    ),
    ThoughtFramePayload(
        state = "SUCCESS",
        activity = "Checking calendar availability",
        thought = "Compared requested departure window with mock calendar events.",
        connector = "calendar_mock"
    ),
    ThoughtFramePayload(
        state = "RUNNING",
        activity = "Ranking flight options",
        thought = "Sorting direct flights by arrival time, duration, and budget fit.",
        connector = "travel_mock"
    )
)

fun AnimatedTimelineItem(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        visible = true
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(durationMillis = 280, easing = LinearOutSlowInEasing)) +
            slideInVertically(
                initialOffsetY = { 32 },
                animationSpec = tween(durationMillis = 280, easing = LinearOutSlowInEasing)
            ),
        modifier = modifier
    ) {
        content()
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C0E)
@Composable
fun ChatScreenPreviewDefault() {
    UniversalMessengerTheme {
        ChatScreenPreview()
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C0E)
@Composable
fun ChatScreenEmptyPreview() {
    val listState = rememberLazyListState()
    UniversalMessengerTheme {
        ChatShell(
            activeAgentName = "Hermes",
            messages = emptyList(),
            listState = listState,
            inputPlaceholder = "Message Hermes..."
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C0E)
@Composable
fun ChatScreenStreamingInputPreview() {
    val listState = rememberLazyListState()
    UniversalMessengerTheme {
        ChatShell(
            activeAgentName = "Hermes",
            messages = emptyList(),
            listState = listState,
            inputPlaceholder = "Message Hermes...",
            attachments = HermesMockAttachments.take(2),
            streamingState = StreamingState.Loading
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C0E)
@Composable
fun ChatScreenErrorPreview() {
    val listState = rememberLazyListState()
    UniversalMessengerTheme {
        ChatShell(
            activeAgentName = "Hermes",
            messages = emptyList(),
            listState = listState,
            inputPlaceholder = "Message Hermes...",
            streamingState = StreamingState.Error(
                message = "Gateway unavailable in local prototype.",
                text = "I found two likely options before the stream paused."
            )
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C0E)
@Composable
fun ChatScreenNoAgentPreview() {
    val listState = rememberLazyListState()
    UniversalMessengerTheme {
        ChatShell(
            activeAgentName = "No agent",
            messages = emptyList(),
            listState = listState,
            inputPlaceholder = "Choose agent first...",
            noAgentSelectedState = NoAgentSelectedState()
        )
    }
}
