package com.universal.messenger.ui.settings

import com.universal.messenger.ui.theme.AwwalIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Switch
import com.universal.messenger.ui.theme.AwwalIconContainer
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.R
import com.universal.messenger.BuildConfig
import com.universal.messenger.network.AuditEventDto
import com.universal.messenger.network.DeviceSummaryDto
import com.universal.messenger.prefs.AppearanceSettings
import com.universal.messenger.prefs.ThemeMode
import com.universal.messenger.ui.theme.AdaptiveContentWidth
import com.universal.messenger.ui.theme.AwwalActionRow
import com.universal.messenger.ui.theme.AwwalGroupDivider
import com.universal.messenger.ui.theme.AwwalListChevron
import com.universal.messenger.ui.theme.AwwalLoadingState
import com.universal.messenger.ui.theme.AwwalSectionTitle
import com.universal.messenger.ui.theme.AwwalTonalGroup
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.AwwalFormError
import com.universal.messenger.ui.theme.AwwalStatusPill
import com.universal.messenger.ui.theme.AwwalTabLayout
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.ui.update.UpdateUiBindings
import com.universal.messenger.ui.update.updateStatusText
import com.universal.messenger.updater.UpdateAction
import com.universal.messenger.updater.UpdatePhase
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onOpenVault: () -> Unit,
    onOpenOnboarding: () -> Unit,
    onExportDiagnostics: () -> Unit,
    deliveryNotificationsEnabled: Boolean,
    onRequestDeliveryNotifications: () -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier,
    updateBindings: UpdateUiBindings = UpdateUiBindings(),
    appearance: AppearanceSettings = AppearanceSettings(),
    dynamicColorSupported: Boolean = false,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onDynamicColorChange: (Boolean) -> Unit = {},
    /** T5-F5: opens Settings > Advanced > System status. */
    onOpenSystemStatus: () -> Unit = {},
    /** T4-F3: message previews on the home-screen widget. */
    showWidgetPreviews: Boolean = true,
    onShowWidgetPreviewsChange: (Boolean) -> Unit = {}
) {
    var showGatewayActivity by rememberSaveable { mutableStateOf(false) }
    var showDevices by rememberSaveable { mutableStateOf(false) }
    var pendingDeviceRevocation by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(showGatewayActivity) {
        if (showGatewayActivity) {
            onIntent(ChatIntent.RefreshAuditEvents)
        }
    }
    LaunchedEffect(showDevices) {
        if (showDevices) onIntent(ChatIntent.RefreshDevices)
    }

    AdaptiveContentWidth(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            LargeTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                windowInsets = if (includeStatusBarsPadding) {
                    TopAppBarDefaults.windowInsets
                } else {
                    WindowInsets(0, 0, 0, 0)
                }
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = AwwalTabLayout.horizontalPadding)
                    .testTag("settings-list"),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    bottom = bottomPadding + LocalAwwalTokens.current.spacing.xxl
                ),
                verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.xl)
            ) {
                item {
                    SettingsSection(title = stringResource(R.string.settings_connection_section)) {
                        SettingsRow(
                            icon = AwwalIcons.Cloud,
                            title = stringResource(R.string.settings_gateway_title),
                            supporting = gatewaySupportingText(uiState),
                            onClick = onOpenOnboarding,
                            trailing = {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(
                                        LocalAwwalTokens.current.spacing.xs
                                    ),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AwwalStatusPill(
                                        text = gatewayStatusShortLabel(uiState.gatewayConnectionStatus),
                                        accent = gatewayStatusAccent(uiState.gatewayConnectionStatus),
                                        containerColor = gatewayStatusContainer(uiState.gatewayConnectionStatus),
                                        modifier = Modifier.semantics {
                                            liveRegion = LiveRegionMode.Polite
                                            stateDescription = gatewayStatusShortLabel(
                                                uiState.gatewayConnectionStatus
                                            )
                                        }
                                    )
                                    AwwalListChevron()
                                }
                            }
                        )
                        if (uiState.gatewayUsesDeviceCredential) {
                            SettingsDivider()
                            SettingsRow(
                                icon = AwwalIcons.Devices,
                                title = "Connected phones",
                                supporting = "Review and revoke device access",
                                onClick = { showDevices = true },
                                trailing = { AwwalListChevron() }
                            )
                        }
                        SettingsDivider()
                        SettingsRow(
                            icon = AwwalIcons.Refresh,
                            title = if (uiState.gatewayConnectionStatus == GatewayConnectionStatus.Checking) {
                                stringResource(R.string.settings_checking_connection)
                            } else {
                                stringResource(R.string.settings_check_connection)
                            },
                            supporting = stringResource(R.string.settings_check_connection_supporting),
                            enabled = uiState.gatewayConnectionStatus != GatewayConnectionStatus.Checking,
                            onClick = { onIntent(ChatIntent.RefreshGatewayConnectionStatus) }
                        )
                    }
                }

                item {
                    val notificationsOnState = stringResource(R.string.settings_notifications_state_on)
                    val notificationsOffState = stringResource(R.string.settings_notifications_state_off)
                    SettingsSection(title = stringResource(R.string.settings_chat_section)) {
                        SettingsRow(
                            icon = AwwalIcons.Notifications,
                            title = stringResource(R.string.settings_notifications_title),
                            supporting = if (deliveryNotificationsEnabled) {
                                stringResource(R.string.settings_notifications_enabled)
                            } else {
                                stringResource(R.string.settings_notifications_disabled)
                            },
                            onClick = onRequestDeliveryNotifications,
                            trailing = {
                                AwwalStatusPill(
                                    text = if (deliveryNotificationsEnabled) {
                                        stringResource(R.string.settings_status_on)
                                    } else {
                                        stringResource(R.string.settings_status_off)
                                    },
                                    accent = if (deliveryNotificationsEnabled) {
                                        LocalAwwalTokens.current.semantic.success
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    containerColor = if (deliveryNotificationsEnabled) {
                                        LocalAwwalTokens.current.semantic.successContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    modifier = Modifier.semantics {
                                        stateDescription = if (deliveryNotificationsEnabled) {
                                            notificationsOnState
                                        } else {
                                            notificationsOffState
                                        }
                                    }
                                )
                            }
                        )
                        SettingsDivider()
                        WidgetPreviewsRow(
                            checked = showWidgetPreviews,
                            onCheckedChange = onShowWidgetPreviewsChange
                        )
                    }
                }

                item {
                    SettingsSection(title = stringResource(R.string.settings_appearance_section)) {
                        AppearanceSettingsRows(
                            appearance = appearance,
                            dynamicColorSupported = dynamicColorSupported,
                            onThemeModeChange = onThemeModeChange,
                            onDynamicColorChange = onDynamicColorChange
                        )
                    }
                }

                item {
                    SettingsSection(title = stringResource(R.string.settings_advanced_section)) {
                        SettingsRow(
                            icon = AwwalIcons.MonitorHeart,
                            title = stringResource(R.string.settings_system_status_title),
                            supporting = stringResource(R.string.settings_system_status_supporting),
                            onClick = onOpenSystemStatus
                        )
                        SettingsDivider()
                        SettingsRow(
                            icon = AwwalIcons.BugReport,
                            title = stringResource(R.string.settings_export_diagnostics_title),
                            supporting = stringResource(R.string.settings_export_diagnostics_supporting),
                            onClick = onExportDiagnostics
                        )
                        SettingsDivider()
                        SettingsRow(
                            icon = AwwalIcons.History,
                            title = stringResource(R.string.settings_gateway_activity_title),
                            supporting = stringResource(R.string.settings_gateway_activity_supporting),
                            onClick = { showGatewayActivity = true }
                        )
                        SettingsDivider()
                        SettingsRow(
                            icon = AwwalIcons.VpnKey,
                            title = stringResource(R.string.settings_vault_pairing_title),
                            supporting = stringResource(R.string.settings_vault_pairing_supporting),
                            onClick = onOpenVault
                        )
                    }
                }

                item {
                    SettingsSection(title = "About") {
                        SettingsRow(
                            icon = AwwalIcons.SystemUpdateAlt,
                            title = when (updateBindings.state.phase) {
                                UpdatePhase.CHECKING -> "Checking for updates…"
                                UpdatePhase.AVAILABLE,
                                UpdatePhase.PERMISSION_REQUIRED,
                                UpdatePhase.DOWNLOADING,
                                UpdatePhase.VERIFYING,
                                UpdatePhase.READY,
                                UpdatePhase.INSTALLING,
                                UpdatePhase.FAILED -> "App update"
                                else -> "Check for updates"
                            },
                            supporting = "${updateStatusText(updateBindings.state)} · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            onClick = {
                                if (updateBindings.state.available != null) {
                                    updateBindings.onAction(UpdateAction.ShowDetails)
                                } else {
                                    updateBindings.onAction(UpdateAction.CheckNow)
                                }
                            },
                            trailing = {
                                AwwalStatusPill(
                                    text = updateSettingsStatus(updateBindings.state.phase),
                                    accent = if (updateBindings.state.phase == UpdatePhase.FAILED) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    containerColor = if (updateBindings.state.phase == UpdatePhase.FAILED) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
    }


    if (showGatewayActivity) {
        GatewayActivitySheet(
            uiState = uiState,
            onRefresh = { onIntent(ChatIntent.RefreshAuditEvents) },
            onDismiss = { showGatewayActivity = false }
        )
    }

    if (showDevices) {
        DeviceManagementSheet(
            devices = uiState.devices,
            currentDeviceId = uiState.currentGatewayDeviceId,
            loading = uiState.devicesLoading,
            error = uiState.devicesError,
            onRefresh = { onIntent(ChatIntent.RefreshDevices) },
            onRevoke = { pendingDeviceRevocation = it.deviceId },
            onDismiss = { showDevices = false }
        )
    }

    pendingDeviceRevocation?.let { deviceId ->
        val device = uiState.devices.firstOrNull { it.deviceId == deviceId }
        AlertDialog(
            onDismissRequest = { pendingDeviceRevocation = null },
            title = { Text("Revoke ${device?.label ?: "device"}?") },
            text = {
                Text(
                    if (deviceId == uiState.currentGatewayDeviceId) {
                        "This is the current phone. Revoking it will require account sign-in or local recovery to reconnect."
                    } else {
                        "That phone will immediately lose access to this Gateway. Chats on other phones are unaffected."
                    }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onIntent(ChatIntent.RevokeDevice(deviceId))
                    pendingDeviceRevocation = null
                }) { Text("Revoke") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeviceRevocation = null }) { Text("Cancel") }
            }
        )
    }
}

private fun updateSettingsStatus(phase: UpdatePhase): String = when (phase) {
    UpdatePhase.CHECKING -> "Checking"
    UpdatePhase.AVAILABLE -> "Available"
    UpdatePhase.DOWNLOADING -> "Downloading"
    UpdatePhase.VERIFYING -> "Verifying"
    UpdatePhase.PERMISSION_REQUIRED -> "Permission"
    UpdatePhase.READY -> "Ready"
    UpdatePhase.INSTALLING -> "Installing"
    UpdatePhase.COMPLETED,
    UpdatePhase.UP_TO_DATE -> "Current"
    UpdatePhase.FAILED -> "Retry"
    UpdatePhase.IDLE -> "Stable"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeviceManagementSheet(
    devices: List<DeviceSummaryDto>,
    currentDeviceId: String?,
    loading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onRevoke: (DeviceSummaryDto) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = LocalAwwalTokens.current.spacing.xl)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LocalAwwalTokens.current.spacing.lg),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Connected phones", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Each phone has an independent credential. Gateway and Hermes keys never appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val refreshDevicesLabel = stringResource(R.string.settings_refresh_devices)
                AwwalTooltip(label = refreshDevicesLabel) {
                    IconButton(onClick = onRefresh, enabled = !loading) {
                        Icon(AwwalIcons.Refresh, contentDescription = refreshDevicesLabel)
                    }
                }
            }
            error?.let {
                AwwalFormError(
                    message = it,
                    modifier = Modifier.padding(LocalAwwalTokens.current.spacing.lg)
                )
            }
            when {
                loading && devices.isEmpty() -> AwwalLoadingState(
                    label = stringResource(R.string.settings_loading_devices),
                    supporting = stringResource(R.string.settings_loading_devices_supporting),
                    modifier = Modifier.padding(LocalAwwalTokens.current.spacing.lg)
                )
                devices.isEmpty() -> Text(
                    "No active device records were returned.",
                    modifier = Modifier.padding(LocalAwwalTokens.current.spacing.lg)
                )
                else -> LazyColumn(modifier = Modifier.heightIn(max = 440.dp)) {
                    items(devices, key = { it.deviceId }) { device ->
                        ListItem(
                            supportingContent = {
                                Text("Last used ${formatDeviceTime(device.lastSeenAt)}")
                            },
                            trailingContent = {
                                val revokeLabel = "Revoke ${device.label}"
                                AwwalTooltip(label = revokeLabel) {
                                    IconButton(onClick = { onRevoke(device) }) {
                                        Icon(AwwalIcons.DeleteOutline, contentDescription = revokeLabel)
                                    }
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        ) {
                            Text(
                                if (device.deviceId == currentDeviceId) "${device.label} (this phone)" else device.label
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

private fun formatDeviceTime(timestamp: Long?): String = timestamp?.let {
    java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
        .format(java.util.Date(it))
} ?: "never"

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        AwwalSectionTitle(text = title)
        AwwalTonalGroup(content = content)
    }
}

@Composable
private fun SettingsRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    supporting: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null
) {
    AwwalActionRow(
        icon = icon,
        headline = title,
        supporting = supporting,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        trailingContent = trailing
    )
}

/**
 * T4-F3: home-screen privacy toggle. A toggleable [ListItem] with a decorative [Switch] (one focus
 * stop announcing On/Off), same pattern as the dynamic color row.
 */
@Composable
private fun WidgetPreviewsRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    ListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .testTag("widget-previews-toggle"),
        leadingContent = { AwwalIconContainer(icon = AwwalIcons.Visibility) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        supportingContent = {
            Text(
                text = stringResource(R.string.settings_widget_previews_supporting),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            selectedContainerColor = Color.Transparent,
            selectedContentColor = MaterialTheme.colorScheme.onSurface,
            selectedLeadingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    ) {
        Text(
            text = stringResource(R.string.settings_widget_previews_title),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun SettingsDivider() {
    AwwalGroupDivider()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GatewayActivitySheet(
    uiState: ChatUiState,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = LocalAwwalTokens.current.spacing.xl)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LocalAwwalTokens.current.spacing.lg),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_gateway_activity_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.settings_gateway_activity_sheet_supporting),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val refreshLabel = stringResource(R.string.settings_refresh_gateway_activity)
                AwwalTooltip(label = refreshLabel) {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !uiState.auditLogLoading
                    ) {
                        Icon(
                            imageVector = AwwalIcons.Refresh,
                            contentDescription = refreshLabel
                        )
                    }
                }
            }

            uiState.auditLogError?.let { error ->
                AwwalFormError(
                    message = stringResource(R.string.settings_gateway_activity_error, error),
                    modifier = Modifier.padding(LocalAwwalTokens.current.spacing.lg)
                )
            }

            when {
                uiState.auditLogLoading && uiState.auditEvents.isEmpty() -> {
                    AwwalLoadingState(
                        label = stringResource(R.string.settings_gateway_activity_loading),
                        supporting = stringResource(R.string.settings_loading_activity_supporting),
                        modifier = Modifier.padding(LocalAwwalTokens.current.spacing.lg)
                    )
                }
                uiState.auditEvents.isEmpty() && uiState.auditLogError == null -> {
                    Text(
                        text = stringResource(R.string.settings_gateway_activity_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(LocalAwwalTokens.current.spacing.lg)
                    )
                }
                else -> {
                    LazyColumn {
                        items(uiState.auditEvents.take(20), key = { it.id }) { event ->
                            AuditEventRow(
                                event = event,
                                modifier = Modifier.padding(
                                    horizontal = LocalAwwalTokens.current.spacing.lg,
                                    vertical = LocalAwwalTokens.current.spacing.sm
                                )
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

internal fun gatewayStatusShortLabel(status: GatewayConnectionStatus): String = when (status) {
    GatewayConnectionStatus.Unknown -> "Unknown"
    GatewayConnectionStatus.Checking -> "Checking"
    GatewayConnectionStatus.Online -> "Online"
    GatewayConnectionStatus.NeedsReconnect -> "Reconnect"
    GatewayConnectionStatus.Offline -> "Offline"
}

@Composable
private fun gatewayStatusAccent(status: GatewayConnectionStatus): Color = when (status) {
    GatewayConnectionStatus.Online -> LocalAwwalTokens.current.semantic.success
    GatewayConnectionStatus.Offline,
    GatewayConnectionStatus.NeedsReconnect -> MaterialTheme.colorScheme.error
    GatewayConnectionStatus.Checking,
    GatewayConnectionStatus.Unknown -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun gatewayStatusContainer(status: GatewayConnectionStatus): Color = when (status) {
    GatewayConnectionStatus.Online -> LocalAwwalTokens.current.semantic.successContainer
    GatewayConnectionStatus.Offline,
    GatewayConnectionStatus.NeedsReconnect -> MaterialTheme.colorScheme.errorContainer
    GatewayConnectionStatus.Checking,
    GatewayConnectionStatus.Unknown -> MaterialTheme.colorScheme.surfaceContainerHighest
}

@Composable
private fun gatewaySupportingText(uiState: ChatUiState): String {
    val address = uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl }
    return if (address.isBlank()) {
        stringResource(R.string.settings_gateway_not_configured)
    } else {
        address
    }
}

@Composable
private fun AuditEventRow(
    event: AuditEventDto,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.xxs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = event.type,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = event.timestamp.take(19).replace('T', ' '),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Text(
            text = stringResource(
                R.string.settings_gateway_activity_actor,
                event.actor.ifBlank { "gateway" }
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        val details = event.details.entries
            .sortedBy { it.key }
            .joinToString(" • ") { (key, value) -> "$key=${safeAuditValue(key, value)}" }
        if (details.isNotBlank()) {
            Text(
                text = details,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

internal fun safeAuditValue(
    key: String,
    value: JsonElement
): String = safeAuditElement(key = key, value = value, depth = 0).take(96)

private val sensitiveAuditTerms = listOf(
    "key", "token", "secret", "password", "credential", "authorization", "cookie",
    "setupcode", "setup_code", "pairingcode", "pairing_code", "claimcode", "claim_code"
)

private fun safeAuditElement(key: String, value: JsonElement, depth: Int): String {
    if (sensitiveAuditTerms.any(key.lowercase()::contains)) return "[redacted]"
    if (depth >= 3) return "[truncated]"

    return when (value) {
        is JsonObject -> value.entries
            .sortedBy { it.key }
            .take(8)
            .joinToString(prefix = "{", postfix = "}", separator = ", ") { (childKey, childValue) ->
                "$childKey=${safeAuditElement(childKey, childValue, depth + 1)}"
            }
        is JsonArray -> value
            .take(8)
            .joinToString(prefix = "[", postfix = "]", separator = ", ") { child ->
                safeAuditElement(key, child, depth + 1)
            }
        is JsonPrimitive -> sanitizeAuditText(value.contentOrNull ?: value.toString())
    }
}

private fun sanitizeAuditText(raw: String): String {
    val containsCredential = raw.contains("Bearer ", ignoreCase = true) ||
        Regex(
            pattern = "(?i)(api[_-]?key|token|secret|password|credential|authorization|cookie|setup[_-]?code|pairing[_-]?code|claim[_-]?code|code)\\s*[:=]"
        ).containsMatchIn(raw) ||
        Regex(pattern = "(?i)https?://[^/@\\s]+:[^/@\\s]+@").containsMatchIn(raw) ||
        Regex(pattern = "(?i)\\b(sk|pk|ghp|xox[baprs])-[A-Za-z0-9_-]{8,}").containsMatchIn(raw) ||
        Regex(pattern = "(?i)\\bum_[A-Za-z0-9_-]{6,}").containsMatchIn(raw)
    return if (containsCredential) "[redacted]" else raw
}
