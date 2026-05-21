package com.universal.messenger.ui

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.universal.messenger.model.StreamingState
import com.universal.messenger.ui.preview.HermesPreviewChatShell
import com.universal.messenger.ui.preview.HermesPreviewFixtures
import com.universal.messenger.ui.theme.UniversalMessengerTheme

@Composable
fun ChatScreenPreview(
    modifier: Modifier = Modifier
) {
    HermesPreviewChatShell(
        listState = rememberLazyListState(),
        modifier = modifier,
        messages = HermesPreviewFixtures.normalMessages,
        streamingState = HermesPreviewFixtures.activeStreamingState,
        cardPayloads = HermesPreviewFixtures.googleCardPayloads.take(2),
        fileOcrPayload = HermesPreviewFixtures.ocrPayload,
        thoughts = HermesPreviewFixtures.ocrThoughts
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
