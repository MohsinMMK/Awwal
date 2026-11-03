package com.universal.messenger.ui.states

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.ui.theme.AwwalSectionHeader
import com.universal.messenger.ui.theme.AwwalStatusPill

@Composable
fun NoAgentSelectedPlaceholder(
    modifier: Modifier = Modifier,
    state: NoAgentSelectedState = NoAgentSelectedState(),
    onChooseAgent: (() -> Unit)? = null
) {
    val tokens = LocalAwwalTokens.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(tokens.spacing.xxs / 2, MaterialTheme.colorScheme.outline),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.md)
        ) {
            AwwalStatusPill(text = "Agent required", accent = MaterialTheme.colorScheme.primary)
            AwwalSectionHeader(
                eyebrow = "Workspace routing",
                title = state.title,
                subtitle = state.message
            )
            FilledTonalButton(
                onClick = { onChooseAgent?.invoke() },
                enabled = onChooseAgent != null,
            ) {
                Text(
                    text = state.actionLabel,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
