package com.universal.messenger.ui.preview

import com.universal.messenger.model.StreamingState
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
import com.universal.messenger.ui.agents.AgentCompactSelector
import com.universal.messenger.ui.agents.AgentProfileSelector
import com.universal.messenger.ui.agents.MockAgentCatalog
import com.universal.messenger.ui.states.OfflineModeBanner
import com.universal.messenger.ui.states.StreamingErrorStateCard
import com.universal.messenger.ui.theme.HermesDarkTokens
import com.universal.messenger.ui.theme.UniversalMessengerTheme

@Preview(name = "Agents / compact selector", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewAgentCompactGallery() {
    UniversalMessengerTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            AgentCompactSelector(
                agents = MockAgentCatalog.defaultAgents,
                selectedAgentId = "hermes",
                onAgentSelected = {},
                modifier = Modifier.padding(vertical = HermesDarkTokens.spacing.md)
            )
        }
    }
}

@Preview(name = "Agents / profile selector", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewAgentProfileGallery() {
    UniversalMessengerTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            AgentProfileSelector(
                agents = MockAgentCatalog.defaultAgents,
                selectedAgentId = "aether",
                onAgentSelected = {},
                title = "Preview agents"
            )
        }
    }
}

@Preview(name = "States / offline and error cards", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewOfflineAndErrorStates() {
    UniversalMessengerTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(HermesDarkTokens.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md)
            ) {
                OfflineModeBanner(state = HermesPreviewFixtures.mockOfflineState)
                StreamingErrorStateCard(
                    state = HermesPreviewFixtures.errorState as StreamingState.Error,
                    onRetry = {}
                )
            }
        }
    }
}

@Preview(name = "States / offline chat", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewOfflineChatState() {
    UniversalMessengerTheme(darkTheme = true) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.normalMessages,
            offlineModeState = HermesPreviewFixtures.mockOfflineState
        )
    }
}
