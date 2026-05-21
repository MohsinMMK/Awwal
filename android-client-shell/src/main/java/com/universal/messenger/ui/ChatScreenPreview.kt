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
import com.universal.messenger.ui.chat.ChatMessageAuthor
import com.universal.messenger.ui.chat.ChatMessageUi
import com.universal.messenger.ui.chat.ChatShell
import com.universal.messenger.ui.chat.HermesMockMessages
import com.universal.messenger.ui.theme.UniversalMessengerTheme

@Composable
fun ChatScreenPreview(
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    val streamingPreviewMessages = HermesMockMessages + ChatMessageUi(
        id = "assistant-streaming-preview",
        author = ChatMessageAuthor.Assistant,
        text = "Checking live availability and ranking fastest options",
        timestamp = "now",
        isStreaming = true
    )

    ChatShell(
        activeAgentName = "Hermes",
        messages = streamingPreviewMessages,
        listState = listState,
        modifier = modifier,
        inputPlaceholder = "Message Hermes...",
        timelineItem = { content ->
            AnimatedTimelineItem { content() }
        }
    )
}

@Composable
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
