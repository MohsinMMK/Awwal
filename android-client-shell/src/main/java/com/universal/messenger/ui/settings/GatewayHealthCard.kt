package com.universal.messenger.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.universal.messenger.network.SetupDiscoverHermesDto
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.HermesGroupCard
import com.universal.messenger.ui.theme.HermesInsetDivider
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.QuietSuccess
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus

private enum class HealthTone { Ok, Warn, Pending }

@Composable
fun GatewayHealthCard(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    modifier: Modifier = Modifier
) {
    val hermes = uiState.setupDiscover?.hermes
    val gatewayOnline = uiState.gatewayConnectionStatus == GatewayConnectionStatus.Online
    val checking = uiState.gatewayConnectionStatus == GatewayConnectionStatus.Checking

    HermesGroupCard(modifier = modifier) {
        Column(
            modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Gateway health",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall
                )
                TextButton(
                    enabled = !checking,
                    onClick = { onIntent(ChatIntent.RefreshGatewayConnectionStatus) }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.padding(end = LocalHermesTokens.current.spacing.xs)
                    )
                    Text(if (checking) "Checking…" else "Refresh")
                }
            }
            Text(
                text = "Discover data from /api/setup/discover. Bridge and upstream keys stay on the VPS.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            uiState.setupDiscoverError?.let { error ->
                HermesFormError("Discover unavailable: $error")
            }
            HermesInsetDivider()
            HealthRow(
                label = "Gateway",
                detail = gatewayHealthDetail(uiState),
                tone = gatewayHealthTone(uiState.gatewayConnectionStatus)
            )
            HermesInsetDivider()
            HealthRow(
                label = "Hermes bridge",
                detail = bridgeHealthDetail(hermes, gatewayOnline),
                tone = bridgeHealthTone(hermes, gatewayOnline)
            )
            HermesInsetDivider()
            HealthRow(
                label = "Hermes upstream",
                detail = upstreamHealthDetail(hermes, gatewayOnline),
                tone = upstreamHealthTone(hermes, gatewayOnline)
            )
            HermesInsetDivider()
            HealthRow(
                label = "Hermes registered",
                detail = registeredHealthDetail(hermes, uiState),
                tone = registeredHealthTone(hermes, uiState)
            )
        }
    }
}

@Composable
private fun HealthRow(
    label: String,
    detail: String,
    tone: HealthTone
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xxs)
        ) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                text = detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        HermesStatusPill(
            text = when (tone) {
                HealthTone.Ok -> "OK"
                HealthTone.Warn -> "Check"
                HealthTone.Pending -> "…"
            },
            accent = healthToneColor(tone),
            modifier = Modifier.padding(start = LocalHermesTokens.current.spacing.sm)
        )
    }
}

@Composable
private fun healthToneColor(tone: HealthTone): Color = when (tone) {
    HealthTone.Ok -> QuietSuccess
    HealthTone.Warn -> MaterialTheme.colorScheme.error
    HealthTone.Pending -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun gatewayHealthDetail(uiState: ChatUiState): String = when (uiState.gatewayConnectionStatus) {
    GatewayConnectionStatus.Online -> "Gateway responded at ${uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl }}."
    GatewayConnectionStatus.Checking -> "Probing gateway…"
    GatewayConnectionStatus.Offline -> "Cannot reach gateway. Verify URL, TLS, and VPS service."
    GatewayConnectionStatus.Unknown -> "Tap Refresh to probe the gateway."
}

private fun gatewayHealthTone(status: GatewayConnectionStatus): HealthTone = when (status) {
    GatewayConnectionStatus.Online -> HealthTone.Ok
    GatewayConnectionStatus.Checking -> HealthTone.Pending
    GatewayConnectionStatus.Offline -> HealthTone.Warn
    GatewayConnectionStatus.Unknown -> HealthTone.Warn
}

private fun bridgeHealthDetail(hermes: SetupDiscoverHermesDto?, gatewayOnline: Boolean): String = when {
    !gatewayOnline -> "Load after gateway is online."
    hermes == null -> "Discover not loaded yet."
    !hermes.bridgeEnabled -> "HERMES_BRIDGE_ENABLED is false on the gateway."
    hermes.bridgeReady -> "Bridge keys and upstream URL configured server-side."
    else -> "Bridge enabled but keys need VPS configuration."
}

private fun bridgeHealthTone(hermes: SetupDiscoverHermesDto?, gatewayOnline: Boolean): HealthTone = when {
    !gatewayOnline || hermes == null -> HealthTone.Pending
    !hermes.bridgeEnabled -> HealthTone.Warn
    hermes.bridgeReady -> HealthTone.Ok
    else -> HealthTone.Warn
}

private fun upstreamHealthDetail(hermes: SetupDiscoverHermesDto?, gatewayOnline: Boolean): String = when {
    !gatewayOnline -> "Requires an online gateway."
    hermes == null -> "Refresh to load upstream status."
    !hermes.bridgeEnabled -> "Enable the Hermes bridge first."
    hermes.upstreamHealthy -> "Hermes loopback upstream responded healthy."
    else -> "Gateway cannot reach Hermes on VPS (container, :8642, HERMES_UPSTREAM_KEY)."
}

private fun upstreamHealthTone(hermes: SetupDiscoverHermesDto?, gatewayOnline: Boolean): HealthTone = when {
    !gatewayOnline || hermes == null -> HealthTone.Pending
    !hermes.bridgeEnabled -> HealthTone.Warn
    hermes.upstreamHealthy -> HealthTone.Ok
    else -> HealthTone.Warn
}

private fun registeredHealthDetail(hermes: SetupDiscoverHermesDto?, uiState: ChatUiState): String {
    val registered = uiState.availableAgents.any { it.agentId == "hermes" } || hermes?.registered == true
    return if (registered) {
        "Hermes is registered and available in Agents."
    } else {
        "Tap Add Hermes in the wizard or Agents tab."
    }
}

private fun registeredHealthTone(hermes: SetupDiscoverHermesDto?, uiState: ChatUiState): HealthTone {
    val registered = uiState.availableAgents.any { it.agentId == "hermes" } || hermes?.registered == true
    return if (registered) HealthTone.Ok else HealthTone.Warn
}