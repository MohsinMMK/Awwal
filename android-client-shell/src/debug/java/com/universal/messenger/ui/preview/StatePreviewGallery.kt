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
import com.universal.messenger.ui.states.ConnectionStatusBanner
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.ui.theme.UniversalMessengerTheme

@Preview(name = "States / offline banner", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewOfflineBanner() {
    UniversalMessengerTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(LocalAwwalTokens.current.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.md)
            ) {
                ConnectionStatusBanner(
                    state = HermesPreviewFixtures.offlineBanner,
                    onRetry = {},
                    onReconnect = {}
                )
            }
        }
    }
}

@Preview(name = "States / offline chat", showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
fun PreviewOfflineChatState() {
    UniversalMessengerTheme(darkTheme = false) {
        HermesPreviewChatShell(
            listState = rememberLazyListState(),
            messages = HermesPreviewFixtures.normalMessages,
            connectionBanner = HermesPreviewFixtures.offlineBanner
        )
    }
}
