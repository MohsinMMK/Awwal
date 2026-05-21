package com.universal.messenger.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.ui.theme.HermesDarkTokens

@Composable
fun EmptyTimelinePlaceholder(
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
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            Text(
                text = "No messages yet",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Start conversation when next slice wires input and streaming.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
