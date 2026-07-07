package com.universal.messenger.ui.preview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.universal.messenger.model.StreamingState
import com.universal.messenger.ui.GenerativeUiRenderer
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.UniversalMessengerTheme

@Preview(name = "Chat / normal", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatNormal() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(listState = rememberLazyListState())
    }
}

@Preview(name = "Chat / empty", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatEmpty() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.emptyMessages,
            thoughts = emptyList(),
            offlineModeState = HermesPreviewFixtures.onlineState
        )
    }
}

@Preview(name = "Chat / streaming", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatStreaming() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.streamingMessages,
            streamingState = HermesPreviewFixtures.activeStreamingState
        )
    }
}

@Preview(name = "Chat / loading input", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatLoadingInput() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.streamingMessages,
            streamingState = HermesPreviewFixtures.loadingState
        )
    }
}

@Preview(name = "Chat / code block", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatCodeBlock() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.codeBlockMessages,
            thoughts = emptyList(),
            offlineModeState = HermesPreviewFixtures.onlineState
        )
    }
}

@Preview(name = "Chat / retry queue", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatRetryQueue() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.retryQueueMessages,
            thoughts = emptyList(),
            offlineModeState = HermesPreviewFixtures.onlineState,
            queuedRetryCount = 1,
            failedRetryCount = 1
        )
    }
}

@Preview(name = "Chat / attachment previews", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatAttachmentPreviews() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.ocrMessages,
            fileOcrPayload = HermesPreviewFixtures.ocrPayload,
            thoughts = emptyList(),
            offlineModeState = HermesPreviewFixtures.onlineState
        )
    }
}

@Preview(name = "Chat / file OCR", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatFileOcr() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.ocrMessages,
            fileOcrPayload = HermesPreviewFixtures.ocrPayload,
            thoughts = HermesPreviewFixtures.ocrThoughts
        )
    }
}

@Preview(name = "Chat / stream error", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatStreamError() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.errorMessages,
            streamingState = HermesPreviewFixtures.errorState
        )
    }
}

@Preview(name = "Chat / no agent", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatNoAgent() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = emptyList(),
            thoughts = emptyList(),
            noAgentSelectedState = HermesPreviewFixtures.noAgentState
        )
    }
}

@Preview(name = "Cards / Workspace and SDUI", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewWorkspaceAndSduiCards() {
    UniversalMessengerTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(LocalHermesTokens.current.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
            ) {
                HermesPreviewFixtures.googleCardPayloads.forEach { payload ->
                    GenerativeUiRenderer(
                        schema = payload,
                        onActionClick = { _, _ -> },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                GenerativeUiRenderer(
                    schema = HermesPreviewFixtures.ocrPayload,
                    onActionClick = { _, _ -> },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Preview(name = "Chat / done streaming", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewChatDoneStreaming() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.streamingMessages,
            streamingState = StreamingState.Done("Done — mock stream rendered complete reply."),
            offlineModeState = HermesPreviewFixtures.onlineState
        )
    }
}
