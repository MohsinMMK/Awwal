package com.universal.messenger.ui.agents

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesSectionHeader
import com.universal.messenger.ui.theme.HermesTabLayout
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.UniversalMessengerTheme

@Composable
fun AgentProfileSelector(
    agents: List<AgentPickerModel>,
    selectedAgentId: String,
    onAgentSelected: (agentId: String) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Choose agent",
    subtitle: String = "Match work mode to agent strengths.",
    showHeader: Boolean = true
) {
    Column(
        modifier = modifier
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
    ) {
        if (showHeader) {
            HermesSectionHeader(
                eyebrow = "Agent hub",
                title = title,
                subtitle = subtitle
            )
        }
        agents.forEach { agent ->
            AgentProfileCard(
                agent = agent,
                selected = agent.agentId == selectedAgentId,
                onClick = { onAgentSelected(agent.agentId) }
            )
        }
    }
}

@Composable
private fun AgentProfileCard(
    agent: AgentPickerModel,
    selected: Boolean,
    onClick: () -> Unit
) {
    val accentColor = agent.accent.tone.color()
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface
        ),
        shape = LocalHermesTokens.current.radius.largeShape,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) accentColor else LocalHermesTokens.current.borders.subtle
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 2.dp else 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(LocalHermesTokens.current.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
            ) {
                Box(
                    modifier = Modifier
                        .size(HermesTabLayout.avatarSize)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = if (selected) 0.26f else 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = agent.initials,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = agent.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = agent.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HermesStatusPill(
                    text = if (selected) "Active" else agent.accent.label,
                    accent = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AgentTaskTags(tags = agent.taskTags, accentColor = accentColor)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AgentTaskTags(
    tags: List<String>,
    accentColor: Color
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
    ) {
        tags.forEach { tag ->
            AssistChip(
                onClick = {},
                label = {
                    Text(
                        text = tag,
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = accentColor.copy(alpha = 0.10f),
                    labelColor = accentColor
                ),
                border = AssistChipDefaults.assistChipBorder(
                    enabled = true,
                    borderColor = accentColor.copy(alpha = 0.24f)
                )
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
private fun AgentProfileSelectorPreview() {
    UniversalMessengerTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            AgentProfileSelector(
                agents = MockAgentCatalog.defaultAgents,
                selectedAgentId = "openclaw",
                onAgentSelected = {}
            )
        }
    }
}
