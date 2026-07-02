package com.universal.messenger.ui.agents

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.universal.messenger.ui.theme.AccentHighlight
import com.universal.messenger.ui.theme.AccentSuccess
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesSectionHeader
import com.universal.messenger.ui.theme.QuietWarning
import com.universal.messenger.ui.theme.UniversalMessengerTheme

@Composable
fun AgentCompactSelector(
    agents: List<AgentPickerModel>,
    selectedAgentId: String,
    onAgentSelected: (agentId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, LocalHermesTokens.current.borders.subtle),
        shape = LocalHermesTokens.current.radius.largeShape
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
        ) {
            HermesSectionHeader(
                eyebrow = "Agent shortcuts",
                title = "Quick switch",
                subtitle = "Compact lane for fast context changes."
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = LocalHermesTokens.current.spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
            ) {
                items(agents, key = { it.agentId }) { agent ->
                    AgentChip(
                        agent = agent,
                        selected = agent.agentId == selectedAgentId,
                        onClick = { onAgentSelected(agent.agentId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AgentChip(
    agent: AgentPickerModel,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accentColor = agent.accent.tone.color()
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs),
                modifier = Modifier.heightIn(min = 28.dp)
            ) {
                Text(
                    text = agent.initials,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else accentColor
                )
                Text(
                    text = agent.name,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = accentColor,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            labelColor = MaterialTheme.colorScheme.onSurface
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = LocalHermesTokens.current.borders.default,
            selectedBorderColor = accentColor,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp
        ),
        shape = LocalHermesTokens.current.radius.pillShape
    )
}

@Composable
internal fun AgentTone.color(): Color = when (this) {
    AgentTone.Slate -> AccentHighlight
    AgentTone.Success -> AccentSuccess
    AgentTone.Warning -> QuietWarning
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
private fun AgentCompactSelectorPreview() {
    UniversalMessengerTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            AgentCompactSelector(
                agents = MockAgentCatalog.defaultAgents,
                selectedAgentId = "hermes",
                onAgentSelected = {},
                modifier = Modifier.padding(vertical = LocalHermesTokens.current.spacing.md)
            )
        }
    }
}
