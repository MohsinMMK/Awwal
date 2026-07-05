package com.universal.messenger.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.universal.messenger.model.EmptyTimelineState
import com.universal.messenger.ui.theme.LocalHermesTokens

@Composable
fun EmptyTimelinePlaceholder(
    modifier: Modifier = Modifier,
    state: EmptyTimelineState = EmptyTimelineState()
) {
    val tokens = LocalHermesTokens.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = tokens.spacing.lg,
                vertical = tokens.spacing.xxl
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.md)
    ) {
        Text(
            text = "Ready when you are".uppercase(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = state.title,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Text(
            text = state.message,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = tokens.spacing.xxl * 10)
        )
        FlowRow(
            modifier = Modifier
                .padding(top = tokens.spacing.xs)
                .widthIn(max = tokens.spacing.xxl * 14),
            horizontalArrangement = Arrangement.spacedBy(
                space = tokens.spacing.sm,
                alignment = Alignment.CenterHorizontally
            ),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            state.suggestions.forEach { suggestion ->
                Text(
                    text = suggestion,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(
                        horizontal = tokens.spacing.sm,
                        vertical = tokens.spacing.xs
                    )
                )
            }
        }
    }
}
