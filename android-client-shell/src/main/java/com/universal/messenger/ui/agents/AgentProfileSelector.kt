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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SmartToy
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
import com.universal.messenger.ui.theme.AwwalGroupDivider
import com.universal.messenger.ui.theme.AwwalSelectableRow
import com.universal.messenger.ui.theme.AwwalTonalGroup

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
        AwwalTonalGroup {
            agents.forEachIndexed { index, agent ->
                val selected = agent.agentId == selectedAgentId
                AwwalSelectableRow(
                    icon = Icons.Filled.SmartToy,
                    headline = agent.name,
                    supporting = agent.description,
                    selected = selected,
                    onClick = { onAgentSelected(agent.agentId) },
                    trailingContent = {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                )
                if (index < agents.lastIndex) AwwalGroupDivider()
            }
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
