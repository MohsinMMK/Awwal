package com.universal.messenger.ui.states

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.model.StreamingState
import com.universal.messenger.ui.theme.HermesDarkTokens
import com.universal.messenger.ui.theme.QuietDanger

@Composable
fun StreamingErrorStateCard(
    state: StreamingState.Error,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null
) {
    val tokens = HermesDarkTokens
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surfaces.panel,
        border = BorderStroke(tokens.spacing.xxs / 2, QuietDanger.copy(alpha = 0.55f)),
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
                Surface(
                    color = QuietDanger.copy(alpha = 0.16f),
                    shape = tokens.radius.pillShape
                ) {
                    Text(
                        text = "Retry safe",
                        color = QuietDanger,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(
                            horizontal = tokens.spacing.sm,
                            vertical = tokens.spacing.xs
                        )
                    )
                }
            }
            Text(
                text = state.message.ifBlank { "Connection dropped before agent finished." },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
            if (state.text.isNotBlank()) {
                Text(
                    text = "Partial reply saved above input until next send.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium
                )
            }
            Surface(
                onClick = { onRetry?.invoke() },
                enabled = onRetry != null,
                color = tokens.surfaces.panelRaised,
                border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default),
                shape = tokens.radius.pillShape
            ) {
                Text(
                    text = "Try again",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(
                        horizontal = tokens.spacing.md,
                        vertical = tokens.spacing.sm
                    )
                )
            }
        }
    }
}
