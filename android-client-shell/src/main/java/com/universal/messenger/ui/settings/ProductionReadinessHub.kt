package com.universal.messenger.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.universal.messenger.diagnostics.FREE_ONLY_PROFILE
import com.universal.messenger.diagnostics.ReadinessAction
import com.universal.messenger.diagnostics.ReadinessItem
import com.universal.messenger.diagnostics.ReadinessStatus
import com.universal.messenger.diagnostics.buildProductionReadinessReport
import com.universal.messenger.ui.theme.AwwalConnectedFilterChip
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesGroupCard
import com.universal.messenger.ui.theme.HermesInsetDivider
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.QuietSuccess
import com.universal.messenger.viewmodel.ChatUiState

private enum class ReadinessFilter(val label: String) {
    All("All"),
    Ready("Ready"),
    NeedsSetup("Needs setup"),
    Skipped("Skipped")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductionReadinessHub(
    uiState: ChatUiState,
    onReadinessAction: (ReadinessAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val report = buildProductionReadinessReport(uiState, uiState.usesMockStreamFallback)
    var filter by rememberSaveable { mutableStateOf(ReadinessFilter.All) }

    val visibleItems = report.items.filter { item ->
        when (filter) {
            ReadinessFilter.All -> true
            ReadinessFilter.Ready -> item.status == ReadinessStatus.Ready
            ReadinessFilter.NeedsSetup -> item.status == ReadinessStatus.NeedsSetup ||
                item.status == ReadinessStatus.InProgress ||
                item.status == ReadinessStatus.Blocked
            ReadinessFilter.Skipped -> item.status == ReadinessStatus.SkippedFree
        }
    }

    HermesGroupCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
        ) {
            Text(
                text = "Production readiness",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = FREE_ONLY_PROFILE,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)
            ) {
                HermesStatusPill(text = "${report.readyCount} ready", accent = QuietSuccess)
                HermesStatusPill(
                    text = "${report.needsSetupCount} needs setup",
                    accent = MaterialTheme.colorScheme.error
                )
                HermesStatusPill(
                    text = "${report.skippedCount} skipped",
                    accent = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs),
                verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)
            ) {
                ReadinessFilter.entries.forEach { option ->
                    AwwalConnectedFilterChip(
                        selected = filter == option,
                        onClick = { filter = option },
                        label = { Text(option.label) }
                    )
                }
            }
            visibleItems.forEachIndexed { index, item ->
                if (index > 0) {
                    HermesInsetDivider()
                }
                ReadinessItemRow(item = item, onAction = onReadinessAction)
            }
            if (visibleItems.isEmpty()) {
                Text(
                    text = "No items in this filter.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun ReadinessItemRow(
    item: ReadinessItem,
    onAction: (ReadinessAction) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xxs)
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.Top
        ) {
            Text(
                text = item.title,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f)
            )
            HermesStatusPill(
                text = readinessStatusLabel(item.status),
                accent = readinessStatusAccent(item.status),
                modifier = Modifier.padding(start = LocalHermesTokens.current.spacing.sm)
            )
        }
        Text(
            text = item.detail,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        if (item.action != ReadinessAction.None) {
            TextButton(onClick = { onAction(item.action) }) {
                Text(readinessActionLabel(item.action))
            }
        }
    }
}

private fun readinessStatusLabel(status: ReadinessStatus): String = when (status) {
    ReadinessStatus.Ready -> "Ready"
    ReadinessStatus.NeedsSetup -> "Setup"
    ReadinessStatus.InProgress -> "Progress"
    ReadinessStatus.SkippedFree -> "Skipped"
    ReadinessStatus.Blocked -> "Blocked"
}

@Composable
private fun readinessStatusAccent(status: ReadinessStatus): Color = when (status) {
    ReadinessStatus.Ready -> QuietSuccess
    ReadinessStatus.NeedsSetup,
    ReadinessStatus.Blocked -> MaterialTheme.colorScheme.error
    ReadinessStatus.InProgress -> MaterialTheme.colorScheme.primary
    ReadinessStatus.SkippedFree -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun readinessActionLabel(action: ReadinessAction): String = when (action) {
    ReadinessAction.OpenOnboarding -> "Open setup wizard"
    ReadinessAction.OpenGatewayFields -> "Edit gateway fields"
    ReadinessAction.ConnectHermes -> "Add Hermes"
    ReadinessAction.OpenAgents -> "Open Agents"
    ReadinessAction.OpenVault -> "Open Vault"
    ReadinessAction.RefreshGateway -> "Refresh gateway health"
    ReadinessAction.ExportDiagnostics -> "Export diagnostics"
    ReadinessAction.None -> ""
}
