package com.universal.messenger.ui.states

import androidx.compose.foundation.BorderStroke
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
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.ui.theme.HermesDarkTokens

@Composable
fun NoAgentSelectedPlaceholder(
    state: NoAgentSelectedState = NoAgentSelectedState(),
    modifier: Modifier = Modifier,
    onChooseAgent: (() -> Unit)? = null
) {
    val tokens = HermesDarkTokens
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surfaces.panel,
        border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default),
        shape = tokens.radius.largeShape
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.md)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs)) {
                Text(
                    text = state.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = state.message,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Surface(
                onClick = { onChooseAgent?.invoke() },
                enabled = onChooseAgent != null,
                color = tokens.surfaces.panelRaised,
                border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.focus.copy(alpha = 0.55f)),
                shape = tokens.radius.pillShape
            ) {
                Text(
                    text = state.actionLabel,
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
