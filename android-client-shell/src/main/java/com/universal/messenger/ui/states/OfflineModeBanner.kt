package com.universal.messenger.ui.states

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.model.OfflineModeState
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.ui.theme.AwwalSectionHeader
import com.universal.messenger.ui.theme.AwwalStatusPill

@Composable
fun OfflineModeBanner(
    modifier: Modifier = Modifier,
    state: OfflineModeState = OfflineModeState()
) {
    if (!state.enabled) return

    val tokens = LocalAwwalTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.semantic.warningContainer,
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            AwwalStatusPill(
                text = state.label,
                accent = tokens.semantic.warning,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
            AwwalSectionHeader(
                eyebrow = "Offline-first",
                title = "Local mock mode is active",
                subtitle = state.detail
            )
            Text(
                text = "Messages, cards, and thought surfaces still render from local state.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }
    }
}
