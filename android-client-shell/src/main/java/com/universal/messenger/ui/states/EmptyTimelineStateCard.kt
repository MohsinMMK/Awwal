package com.universal.messenger.ui.states

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.model.EmptyTimelineState
import com.universal.messenger.ui.theme.HermesConnectorPill
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesSectionHeader
import com.universal.messenger.ui.theme.HermesSurfaceCard

@Composable
fun EmptyTimelineStateCard(
    state: EmptyTimelineState = EmptyTimelineState(),
    modifier: Modifier = Modifier,
    onSuggestionClick: (String) -> Unit = {}
) {
    var suggestionsExpanded by remember { mutableStateOf(false) }

    HermesSurfaceCard(
        modifier = modifier,
        borderColor = LocalHermesTokens.current.borders.subtle,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(LocalHermesTokens.current.spacing.xl)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.lg)) {
            HermesSectionHeader(
                eyebrow = "Ready when you are",
                title = state.title,
                subtitle = state.message
            )
            FilledTonalButton(
                onClick = { suggestionsExpanded = !suggestionsExpanded },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (suggestionsExpanded) "Hide suggested prompts" else "Suggested prompts",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${state.suggestions.size} options",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = LocalHermesTokens.current.spacing.sm)
                    )
                }
            }
            if (suggestionsExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)) {
                    state.suggestions.forEach { suggestion ->
                        AssistChip(
                            onClick = { onSuggestionClick(suggestion) },
                            label = { Text(suggestion) },
                            trailingIcon = {
                                Text(
                                    text = "Tap to start",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = LocalHermesTokens.current.surfaces.panelRaised,
                                labelColor = MaterialTheme.colorScheme.onSurface
                            ),
                            border = AssistChipDefaults.assistChipBorder(
                                enabled = true,
                                borderColor = LocalHermesTokens.current.borders.default
                            )
                        )
                    }
                }
            }
        }
    }
}
