package com.universal.messenger.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.universal.messenger.model.HermesMockAttachments
import com.universal.messenger.model.StreamingState
import com.universal.messenger.ui.chat.ChatIntegrationRoute
import com.universal.messenger.ui.preview.HermesPreviewChatShell
import com.universal.messenger.ui.preview.HermesPreviewFixtures
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.ChatMessage
import com.universal.messenger.viewmodel.ChatUiState

@Composable
fun ChatScreenPreview(
    modifier: Modifier = Modifier
) {
    ChatIntegrationRoute(
        uiState = ChatUiState(
            messages = listOf(
                ChatMessage.User("Summarize attached receipt, find budget impact, and show itinerary context."),
                ChatMessage.AgentText("Mock stream is checking local files, Workspace cards, and travel context."),
                ChatMessage.GenerativeUiCard("gmail-preview", HermesPreviewFixtures.googleCardPayloads[0]),
                ChatMessage.GenerativeUiCard("itinerary-preview", HermesPreviewFixtures.googleCardPayloads[3]),
                ChatMessage.GenerativeUiCard("ocr-preview", HermesPreviewFixtures.ocrPayload)
            ),
            activeThoughts = HermesPreviewFixtures.ocrThoughts,
            streamingState = HermesPreviewFixtures.activeStreamingState
        ),
        onIntent = {},
        listState = rememberLazyListState(),
        modifier = modifier,
        attachments = HermesMockAttachments
    )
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
        HermesPreviewChatShell(
            listState = listState,
            messages = HermesPreviewFixtures.emptyMessages,
            thoughts = emptyList(),
            offlineModeState = HermesPreviewFixtures.onlineState
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C0E)
@Composable
fun ChatScreenStreamingInputPreview() {
    val listState = rememberLazyListState()
    UniversalMessengerTheme {
        HermesPreviewChatShell(
            listState = listState,
            messages = HermesPreviewFixtures.streamingMessages,
            streamingState = StreamingState.Loading
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C0E)
@Composable
fun ChatScreenErrorPreview() {
    val listState = rememberLazyListState()
    UniversalMessengerTheme {
        HermesPreviewChatShell(
            listState = listState,
            messages = HermesPreviewFixtures.errorMessages,
            streamingState = HermesPreviewFixtures.errorState
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0C0E)
@Composable
fun ChatScreenNoAgentPreview() {
    val listState = rememberLazyListState()
    UniversalMessengerTheme {
        HermesPreviewChatShell(
            listState = listState,
            messages = emptyList(),
            thoughts = emptyList(),
            noAgentSelectedState = HermesPreviewFixtures.noAgentState
        )
    }
}
