package com.universal.messenger.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.ui.CognitivePipeline
import com.universal.messenger.ui.theme.AdaptiveContentWidth
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.HermesGroupCard
import com.universal.messenger.ui.theme.HermesIconListRow
import com.universal.messenger.ui.theme.HermesInsetDivider
import com.universal.messenger.ui.theme.HermesPageHeader
import com.universal.messenger.ui.theme.HermesSectionLabel
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.HermesTabLayout
import com.universal.messenger.ui.theme.HermesTabListPadding
import com.universal.messenger.ui.theme.QuietSuccess
import com.universal.messenger.ui.theme.hermesOutlinedFieldColors
import com.universal.messenger.ui.theme.hermesTabScreen
import com.universal.messenger.ui.thoughts.ThoughtModeSelector
import com.universal.messenger.diagnostics.ReadinessAction
import com.universal.messenger.network.AuditEventDto
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

@Composable
fun SettingsScreen(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onOpenVault: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onExportDiagnostics: () -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier
) {
    var gatewayDraft by rememberSaveable { mutableStateOf(uiState.gatewayBaseUrl) }
    var apiKeyDraft by rememberSaveable { mutableStateOf(uiState.gatewayApiKey) }

    LaunchedEffect(uiState.gatewayBaseUrl) {
        gatewayDraft = uiState.gatewayBaseUrl
    }
    LaunchedEffect(uiState.gatewayApiKey) {
        apiKeyDraft = uiState.gatewayApiKey
    }
    LaunchedEffect(uiState.gatewayBaseUrl, uiState.gatewayApiKey) {
        val effectiveKey = uiState.gatewayApiKey.ifBlank { uiState.defaultGatewayApiKey }
        if (effectiveKey.isNotBlank()) {
            onIntent(ChatIntent.RefreshAuditEvents)
        }
    }

    val hasGatewayChanges = gatewayDraft.trim().trimEnd('/') !=
        uiState.gatewayBaseUrl.trim().trimEnd('/') ||
        apiKeyDraft.trim() != uiState.gatewayApiKey.trim()
    val setupPage = "${uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl }.trimEnd('/')}/setup"

    AdaptiveContentWidth(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .hermesTabScreen(includeStatusBarsPadding, bottomPadding),
        contentPadding = HermesTabListPadding,
        verticalArrangement = Arrangement.spacedBy(HermesTabLayout.sectionSpacing)
    ) {
        item {
            HermesPageHeader(
                title = "Settings",
                subtitle = "Manage gateway connection and app behavior."
            )
        }

        item {
            HermesSectionLabel(text = "Connection")
            HermesGroupCard {
                HermesIconListRow(
                    icon = Icons.Filled.Cloud,
                    headline = "Gateway",
                    supporting = uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl },
                    trailing = {
                        HermesStatusPill(
                            text = gatewayStatusShortLabel(uiState.gatewayConnectionStatus),
                            accent = gatewayStatusAccent(uiState.gatewayConnectionStatus),
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                                stateDescription = gatewayStatusShortLabel(uiState.gatewayConnectionStatus)
                            }
                        )
                    }
                )
                HermesInsetDivider()
                HermesIconListRow(
                    icon = Icons.Filled.People,
                    headline = "Connected agents",
                    supporting = agentCountLabel(uiState.availableAgents.size)
                )
                HermesInsetDivider()
                HermesIconListRow(
                    icon = Icons.Filled.DeveloperMode,
                    headline = "Stream mode",
                    supporting = streamModeLabel(uiState.usesMockStreamFallback)
                )
                HermesInsetDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LocalHermesTokens.current.spacing.md),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = { onIntent(ChatIntent.RefreshGatewayConnectionStatus) },
                        enabled = uiState.gatewayConnectionStatus != GatewayConnectionStatus.Checking
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.padding(end = LocalHermesTokens.current.spacing.xs)
                        )
                        Text(
                            text = if (uiState.gatewayConnectionStatus == GatewayConnectionStatus.Checking) {
                                "Checking…"
                            } else {
                                "Check connection"
                            }
                        )
                    }
                }
            }
        }

        item {
            HermesSectionLabel(text = "Production readiness")
            GatewayHealthCard(uiState = uiState, onIntent = onIntent)
        }

        item {
            ProductionReadinessHub(
                uiState = uiState,
                onReadinessAction = { action ->
                    when (action) {
                        ReadinessAction.OpenOnboarding -> onOpenOnboarding()
                        ReadinessAction.OpenGatewayFields -> Unit
                        ReadinessAction.ConnectHermes -> onIntent(ChatIntent.ConnectHermesOneTap)
                        ReadinessAction.OpenAgents -> onIntent(ChatIntent.OpenAgents)
                        ReadinessAction.OpenVault -> onOpenVault()
                        ReadinessAction.RefreshGateway -> onIntent(ChatIntent.RefreshGatewayConnectionStatus)
                        ReadinessAction.ExportDiagnostics -> onExportDiagnostics()
                        ReadinessAction.None -> Unit
                    }
                }
            )
        }

        item {
            HermesSectionLabel(text = "Gateway server")
            HermesGroupCard {
                Column(
                    modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
                ) {
                    Text(
                        text = "Point the app at your Awwal gateway. Emulator dev builds typically use http://10.0.2.2:3000.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = gatewayDraft,
                        onValueChange = { gatewayDraft = it },
                        label = { Text("Server address") },
                        placeholder = { Text(uiState.defaultGatewayBaseUrl) },
                        supportingText = {
                            Text("Build default: ${uiState.defaultGatewayBaseUrl}")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = hermesOutlinedFieldColors()
                    )
                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text("Access key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        colors = hermesOutlinedFieldColors()
                    )
                    HermesFormError(message = uiState.error)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                gatewayDraft = uiState.defaultGatewayBaseUrl
                                apiKeyDraft = uiState.defaultGatewayApiKey
                                onIntent(ChatIntent.ResetGatewayBaseUrl)
                                onIntent(ChatIntent.ResetGatewayApiKey)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reset")
                        }
                        Button(
                            onClick = {
                                onIntent(ChatIntent.UpdateGatewayCredentials(gatewayDraft, apiKeyDraft))
                            },
                            enabled = hasGatewayChanges && gatewayDraft.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }

        item {
            HermesSectionLabel(text = "Setup")
            HermesGroupCard {
                Column(modifier = Modifier.padding(LocalHermesTokens.current.spacing.md)) {
                    Text(
                        text = "Open $setupPage on another device to generate a 15-minute setup link, then paste it in the wizard. You can also enter server address + access key manually.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = onOpenOnboarding,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = LocalHermesTokens.current.spacing.sm)
                    ) {
                        Text("Open setup wizard")
                    }
                }
            }
        }

        item {
            HermesSectionLabel(text = "Hermes intelligence")
            HermesGroupCard {
                Column(
                    modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.md)
                ) {
                    Text(
                        text = "Keep reasoning telemetry out of the conversation. Show subtle live status in the chat header; inspect deeper activity here when needed.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    ThoughtModeSelector(
                        selectedMode = uiState.thoughtDisplayMode,
                        onModeSelected = { onIntent(ChatIntent.SetThoughtDisplayMode(it)) }
                    )
                    if (uiState.activeThoughts.isEmpty()) {
                        Text(
                            text = "No Hermes activity captured yet. Start a chat and live reasoning/tool signals will appear here.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else if (uiState.thoughtDisplayMode != ThoughtDisplayMode.Hidden) {
                        CognitivePipeline(
                            thoughts = uiState.activeThoughts,
                            displayMode = uiState.thoughtDisplayMode
                        )
                    }
                }
            }
        }

        item {
            HermesSectionLabel(text = "Diagnostics")
            HermesGroupCard {
                Column(
                    modifier = Modifier.padding(LocalHermesTokens.current.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
                ) {
                    Text(
                        text = "Export a redacted support report with app, gateway, agent, chat, and vault state. Access keys, tokens, and secrets are never included.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = onExportDiagnostics,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Export diagnostics")
                    }
                }
            }
        }

        item {
            HermesSectionLabel(text = "Gateway audit")
            HermesGroupCard {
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
                            text = "Recent server events",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall
                        )
                        TextButton(
                            enabled = !uiState.auditLogLoading,
                            onClick = { onIntent(ChatIntent.RefreshAuditEvents) },
                            modifier = Modifier.semantics {
                                stateDescription = if (uiState.auditLogLoading) {
                                    "Loading audit events"
                                } else {
                                    "Audit events ready"
                                }
                            }
                        ) {
                            Text(if (uiState.auditLogLoading) "Loading" else "Refresh")
                        }
                    }
                    Text(
                        text = "Shows authenticated gateway events already redacted by server. Use this to verify agent, vault, and command activity.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    uiState.auditLogError?.let { error ->
                        HermesFormError("Audit log unavailable: $error")
                    }
                    if (uiState.auditEvents.isEmpty() && !uiState.auditLogLoading && uiState.auditLogError == null) {
                        Text(
                            text = "No audit events yet.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    uiState.auditEvents.take(8).forEach { event ->
                        AuditEventRow(event = event)
                    }
                }
            }
        }

        item {
            HermesSectionLabel(text = "Advanced")
            HermesGroupCard {
                HermesIconListRow(
                    icon = Icons.Filled.VpnKey,
                    headline = "Vault pairing",
                    supporting = "Power-user server claim flow with pairing tokens",
                    trailing = {
                        TextButton(onClick = onOpenVault) {
                            Text("Open")
                        }
                    }
                )
            }
        }
        }
    }
}

internal fun gatewayStatusShortLabel(status: GatewayConnectionStatus): String = when (status) {
    GatewayConnectionStatus.Unknown -> "Unknown"
    GatewayConnectionStatus.Checking -> "Checking"
    GatewayConnectionStatus.Online -> "Online"
    GatewayConnectionStatus.Offline -> "Offline"
}

@Composable
private fun gatewayStatusAccent(status: GatewayConnectionStatus): Color = when (status) {
    GatewayConnectionStatus.Online -> QuietSuccess
    GatewayConnectionStatus.Offline -> MaterialTheme.colorScheme.error
    GatewayConnectionStatus.Checking -> MaterialTheme.colorScheme.onSurfaceVariant
    GatewayConnectionStatus.Unknown -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun agentCountLabel(count: Int): String = when (count) {
    0 -> "No agents registered yet"
    1 -> "1 agent registered in this app"
    else -> "$count agents registered in this app"
}

@Composable
private fun AuditEventRow(event: AuditEventDto) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xxs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = event.type,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                text = event.timestamp.take(19).replace('T', ' '),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Text(
            text = "Actor: ${event.actor.ifBlank { "gateway" }}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        val details = event.details.entries
            .sortedBy { it.key }
            .joinToString(" • ") { (key, value) -> "$key=${value.safeAuditValue()}" }
        if (details.isNotBlank()) {
            Text(
                text = details,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

private fun kotlinx.serialization.json.JsonElement.safeAuditValue(): String {
    val raw = (this as? JsonPrimitive)?.contentOrNull ?: toString()
    val redacted = if (
        raw.contains("Bearer ", ignoreCase = true) ||
        raw.contains("token", ignoreCase = true) ||
        raw.contains("secret", ignoreCase = true) ||
        raw.contains("key", ignoreCase = true)
    ) {
        "[redacted]"
    } else {
        raw
    }
    return redacted.take(96)
}

private fun streamModeLabel(usesMockFallback: Boolean): String =
    if (usesMockFallback) {
        "Dev mock fallback enabled for this build"
    } else {
        "Production strict mode — gateway must respond"
    }