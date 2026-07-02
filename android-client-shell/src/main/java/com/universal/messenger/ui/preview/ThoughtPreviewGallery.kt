package com.universal.messenger.ui.preview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.ui.CognitivePipeline
import com.universal.messenger.ui.streaming.StreamingCursor
import com.universal.messenger.ui.streaming.StreamingProgressDots
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.UniversalMessengerTheme

@Preview(name = "Thoughts / hidden", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewThoughtsHidden() {
    UniversalMessengerTheme(darkTheme = false) {
        ThoughtModePreview(mode = ThoughtDisplayMode.Hidden)
    }
}

@Preview(name = "Thoughts / collapsed logs", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewThoughtsCollapsedLogs() {
    UniversalMessengerTheme(darkTheme = false) {
        ThoughtModePreview(mode = ThoughtDisplayMode.CollapsedLogs)
    }
}

@Preview(name = "Thoughts / live pipeline", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewThoughtsLivePipeline() {
    UniversalMessengerTheme(darkTheme = false) {
        ThoughtModePreview(mode = ThoughtDisplayMode.LivePipeline)
    }
}

@Preview(name = "Thoughts / full timeline", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewThoughtsFullTimeline() {
    UniversalMessengerTheme(darkTheme = false) {
        ThoughtModePreview(mode = ThoughtDisplayMode.FullTimeline)
    }
}

@Preview(name = "Streaming / indicator", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewStreamingIndicator() {
    UniversalMessengerTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(LocalHermesTokens.current.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
            ) {
                StreamingProgressDots()
                StreamingCursor()
            }
        }
    }
}

@Preview(name = "Streaming / chat timeline", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewStreamingChatTimeline() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.streamingMessages,
            streamingState = HermesPreviewFixtures.activeStreamingState,
            thoughts = HermesPreviewFixtures.baseThoughts
        )
    }
}

@Composable
private fun ThoughtModePreview(mode: ThoughtDisplayMode) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(LocalHermesTokens.current.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
        ) {
            Text(
                text = "Thought mode: ${mode.name}",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            CognitivePipeline(
                thoughts = HermesPreviewFixtures.ocrThoughts,
                displayMode = mode
            )
            if (mode == ThoughtDisplayMode.Hidden) {
                Text(
                    text = "Hidden mode intentionally suppresses activity logs.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
