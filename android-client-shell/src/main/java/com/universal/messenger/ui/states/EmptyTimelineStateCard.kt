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
import com.universal.messenger.model.EmptyTimelineState
import com.universal.messenger.ui.theme.HermesDarkTokens

@Composable
fun EmptyTimelineStateCard(
    state: EmptyTimelineState = EmptyTimelineState(),
    modifier: Modifier = Modifier
) {
    val tokens = HermesDarkTokens
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surfaces.panel,
        border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.subtle),
        shape = tokens.radius.largeShape
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.xl),
            horizontalAlignment = Alignment.Start,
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
            Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)) {
                state.suggestions.forEach { suggestion ->
                    Surface(
                        color = tokens.surfaces.panelRaised,
                        border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default),
                        shape = tokens.radius.pillShape
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = tokens.spacing.md,
                                vertical = tokens.spacing.sm
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = suggestion,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}
