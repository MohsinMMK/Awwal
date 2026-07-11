package com.universal.messenger.ui.states

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.model.StreamingState
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesStatusPill

@Composable
fun StreamingErrorStateCard(
    state: StreamingState.Error,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null
) {
    val tokens = LocalHermesTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.semantic.dangerContainer,
        shape = tokens.radius.largeShape
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Stream paused",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                HermesStatusPill(
                    text = "Retry available",
                    accent = tokens.semantic.danger,
                    containerColor = tokens.surfaces.panelRaised
                )
            }
            Text(
                text = state.message.ifBlank { "Connection dropped before agent finished." },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            if (state.text.isNotBlank()) {
                Text(
                    text = "Partial reply is still visible above this card.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            FilledTonalButton(
                onClick = { onRetry?.invoke() },
                enabled = onRetry != null,
            ) {
                Text(
                    text = "Try again",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
