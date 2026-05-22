package com.universal.messenger.ui.agents

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import com.universal.messenger.ui.theme.HermesDarkTokens
import com.universal.messenger.ui.theme.SlateSurfaceRaised
import com.universal.messenger.ui.theme.UniversalMessengerTheme

@Composable
fun AgentProfileSelector(
    agents: List<AgentPickerModel>,
    selectedAgentId: String,
    onAgentSelected: (agentId: String) -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Choose agent"
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(HermesDarkTokens.spacing.lg),
        verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Match work mode to agent strengths. Caller owns sheet state and selection.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(HermesDarkTokens.spacing.xs))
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
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(HermesDarkTokens.radius.largeShape)
            .clickable(onClick = onClick),
        color = if (selected) SlateSurfaceRaised else MaterialTheme.colorScheme.surface,
        shape = HermesDarkTokens.radius.largeShape,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) accentColor else HermesDarkTokens.borders.subtle
        ),
        tonalElevation = if (selected) 2.dp else 0.dp
    ) {
        Column(
            modifier = Modifier.padding(HermesDarkTokens.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.md)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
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
                Text(
                    text = if (selected) "Active" else agent.accent.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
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
        horizontalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(HermesDarkTokens.spacing.sm)
    ) {
        tags.forEach { tag ->
            Surface(
                color = accentColor.copy(alpha = 0.10f),
                contentColor = accentColor,
                shape = HermesDarkTokens.radius.pillShape,
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.24f))
            ) {
                Text(
                    text = tag,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = HermesDarkTokens.spacing.md, vertical = HermesDarkTokens.spacing.xs)
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0D10)
@Composable
private fun AgentProfileSelectorPreview() {
    UniversalMessengerTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.background) {
            AgentProfileSelector(
                agents = MockAgentCatalog.defaultAgents,
                selectedAgentId = "openclaw",
                onAgentSelected = {}
            )
        }
    }
}
