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
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesSectionHeader
import com.universal.messenger.ui.theme.HermesStatusPill

@Composable
fun NoAgentSelectedPlaceholder(
    state: NoAgentSelectedState = NoAgentSelectedState(),
    modifier: Modifier = Modifier,
    onChooseAgent: (() -> Unit)? = null
) {
    val tokens = LocalHermesTokens.current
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
            HermesStatusPill(text = "Agent required", accent = MaterialTheme.colorScheme.primary)
            HermesSectionHeader(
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
