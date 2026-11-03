package com.universal.messenger.ui.settings

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.R
import com.universal.messenger.network.SystemBridgeDto
import com.universal.messenger.network.SystemPluginDto
import com.universal.messenger.network.SystemRateLimitDto
import com.universal.messenger.network.SystemStatusDto
import com.universal.messenger.network.SystemStatusFailure
import com.universal.messenger.ui.shell.StatusSemantic
import com.universal.messenger.ui.shell.agentStatusLabel
import com.universal.messenger.ui.shell.agentStatusSemantic
import com.universal.messenger.ui.theme.AdaptiveContentWidth
import com.universal.messenger.ui.theme.AwwalGroupDivider
import com.universal.messenger.ui.theme.AwwalIconContainer
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.AwwalLoadingState
import com.universal.messenger.ui.theme.AwwalPullToRefreshBox
import com.universal.messenger.ui.theme.AwwalSectionTitle
import com.universal.messenger.ui.theme.AwwalStatusPill
import com.universal.messenger.ui.theme.AwwalTabLayout
import com.universal.messenger.ui.theme.AwwalTonalGroup
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.viewmodel.SystemStatusUiState
import kotlinx.coroutines.delay

/**
 * T5-F5: Settings > Advanced > System status, a read-only diagnostic view of T1's
 * `GET /api/system/status`. It does not replace `/healthz`/`/readyz` or "Check connection".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SystemStatusScreen(
    state: SystemStatusUiState,
    gatewayConfigured: Boolean,
    onRefresh: () -> Unit,
    onNavigateBack: () -> Unit,
    onReconnect: () -> Unit,
    onOpenSetup: () -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier,
    gatewayKey: String = "",
    nowMillis: () -> Long = System::currentTimeMillis
) {
    val currentOnRefresh by rememberUpdatedState(onRefresh)
    // Loads on open and again after every gateway credential install, including a re-pair of the
    // same URL from Reconnect (the ViewModel resets the state then; see gatewayKey).
    LaunchedEffect(gatewayKey) { currentOnRefresh() }

    // Re-enables Retry once a server-requested wait elapses: one delay, no ticking live region.
    var clockTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.retryNotBefore) {
        val wait = (state.retryNotBefore ?: return@LaunchedEffect) - nowMillis()
        if (wait > 0) {
            delay(wait)
            clockTick++
        }
    }
    val now = remember(clockTick, state) { nowMillis() }
    val retryAllowed = state.retryNotBefore == null || now >= state.retryNotBefore

    val snackbarHostState = remember { SnackbarHostState() }
    val retryLabel = stringResource(R.string.common_retry)
    val staleFailureText = state.failure?.let {
        stringResource(R.string.system_status_refresh_failed, failureTitle(it, now, state.retryNotBefore))
    }
    // Each failure is shown once: reopening the screen starts from the current serial instead of
    // replaying the last failure (the ViewModel keeps it until the next success). Plain
    // `remember`: a gateway switch or process death restarts the ViewModel serial.
    var shownFailureSerial by remember { mutableIntStateOf(state.failureSerial) }
    val staleFailureRetryEnabled = state.failure?.let { failureMessage(it, now, state.retryNotBefore).retryEnabled } ?: true
    LaunchedEffect(state.failureSerial) {
        if (state.failureSerial < shownFailureSerial) shownFailureSerial = state.failureSerial
        if (state.failureSerial > shownFailureSerial && state.status != null && staleFailureText != null) {
            shownFailureSerial = state.failureSerial
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = staleFailureText,
                // During a server-requested wait (429/503 with Retry-After) a Retry would be a
                // silent no-op, so only the dismiss action is offered; the top-bar Refresh comes
                // back when the wait elapses.
                actionLabel = retryLabel.takeIf { staleFailureRetryEnabled },
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) currentOnRefresh()
        }
    }

    AdaptiveContentWidth(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                LargeTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.system_status_title),
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        val upLabel = stringResource(R.string.system_status_navigate_up)
                        AwwalTooltip(label = upLabel) {
                            IconButton(onClick = onNavigateBack) {
                                Icon(AwwalIcons.ArrowBack, contentDescription = upLabel)
                            }
                        }
                    },
                    actions = {
                        val refreshLabel = stringResource(R.string.system_status_refresh)
                        AwwalTooltip(label = refreshLabel) {
                            IconButton(
                                onClick = onRefresh,
                                enabled = gatewayConfigured && !state.loading && retryAllowed
                            ) {
                                Icon(AwwalIcons.Refresh, contentDescription = refreshLabel)
                            }
                        }
                    },
                    windowInsets = if (includeStatusBarsPadding) {
                        TopAppBarDefaults.windowInsets
                    } else {
                        WindowInsets(0, 0, 0, 0)
                    }
                )
                AwwalPullToRefreshBox(
                    isRefreshing = state.loading && state.status != null,
                    onRefresh = { if (gatewayConfigured && retryAllowed) onRefresh() },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("system-status-pull-refresh")
                ) {
                    val status = state.status
                    val failure = state.failure
                    when {
                        !gatewayConfigured -> MessagePanel(
                            icon = AwwalIcons.Cloud,
                            title = stringResource(R.string.system_status_not_configured),
                            body = stringResource(R.string.system_status_not_configured_body),
                            actionLabel = stringResource(R.string.system_status_open_setup),
                            onAction = onOpenSetup,
                            bottomPadding = bottomPadding
                        )
                        status != null -> SystemStatusList(
                            status = status,
                            stale = failure != null,
                            now = now,
                            bottomPadding = bottomPadding
                        )
                        failure != null && !state.loading -> {
                            val copy = failureMessage(failure, now, state.retryNotBefore)
                            MessagePanel(
                                icon = AwwalIcons.ErrorOutline,
                                title = failureTitle(failure, now, state.retryNotBefore),
                                body = copy.body?.let { stringResource(it) },
                                actionLabel = if (copy.action == FailureAction.Reconnect) {
                                    stringResource(R.string.system_status_reconnect)
                                } else {
                                    retryLabel
                                },
                                actionEnabled = copy.retryEnabled,
                                onAction = if (copy.action == FailureAction.Reconnect) onReconnect else onRefresh,
                                isError = true,
                                bottomPadding = bottomPadding
                            )
                        }
                        else -> Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = AwwalTabLayout.horizontalPadding)
                        ) {
                            AwwalLoadingState(
                                label = stringResource(R.string.system_status_loading),
                                modifier = Modifier.padding(vertical = LocalAwwalTokens.current.spacing.lg)
                            )
                        }
                    }
                }
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomPadding)
            )
        }
    }
}

@Composable
private fun failureTitle(failure: SystemStatusFailure, now: Long, retryNotBefore: Long?): String {
    val copy = failureMessage(failure, now, retryNotBefore)
    return copy.waitSeconds?.let { stringResource(copy.title, it.toInt()) } ?: stringResource(copy.title)
}

@Composable
private fun MessagePanel(
    icon: ImageVector,
    title: String,
    body: String?,
    actionLabel: String,
    onAction: () -> Unit,
    bottomPadding: Dp,
    actionEnabled: Boolean = true,
    isError: Boolean = false
) {
    val tokens = LocalAwwalTokens.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = tokens.spacing.lg)
            .padding(top = tokens.spacing.xxl, bottom = bottomPadding)
            .then(if (isError) Modifier.semantics { error(title) } else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
    ) {
        AwwalIconContainer(
            icon = icon,
            size = 56.dp,
            containerColor = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        body?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Button(onClick = onAction, enabled = actionEnabled) { Text(actionLabel) }
    }
}

@Composable
private fun durationUnits() = DurationUnits(
    day = stringResource(R.string.unit_day_short),
    hour = stringResource(R.string.unit_hour_short),
    minute = stringResource(R.string.unit_minute_short),
    second = stringResource(R.string.unit_second_short),
    minuteLong = stringResource(R.string.unit_minute_long),
    justStarted = stringResource(R.string.system_status_just_started)
)

private fun relativeLabel(atMillis: Long, now: Long): String =
    DateUtils.getRelativeTimeSpanString(
        atMillis,
        now,
        DateUtils.SECOND_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE
    ).toString()

@Composable
private fun SystemStatusList(
    status: SystemStatusDto,
    stale: Boolean,
    now: Long,
    bottomPadding: Dp
) {
    val tokens = LocalAwwalTokens.current
    val units = durationUnits()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = AwwalTabLayout.horizontalPadding)
            .testTag("system-status-list"),
        contentPadding = PaddingValues(bottom = bottomPadding + tokens.spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.xl)
    ) {
        item(key = "overall") { OverallCard(status, stale, now) }
        section("gateway", R.string.system_status_section_gateway) { GatewaySection(status, units) }
        section("store", R.string.system_status_section_store) { StoreSection(status) }
        section("bridges", R.string.system_status_section_bridges) { BridgesSection(status.bridges, now) }
        section("agents", R.string.system_status_section_agents) { AgentsSection(status) }
        section("streams", R.string.system_status_section_streams) { StreamsSection(status, units) }
        section("webhooks", R.string.system_status_section_webhooks) { WebhooksSection(status, now) }
        section("plugins", R.string.system_status_section_plugins) { PluginsSection(status.plugins, now) }
        section("rate-limits", R.string.system_status_section_rate_limits) { RateLimitsSection(status.rateLimits, units) }
        section("devices", R.string.system_status_section_devices) {
            InfoRow(
                icon = AwwalIcons.Devices,
                headline = stringResource(R.string.system_status_devices_active, status.devices.active)
            )
        }
    }
}

private fun LazyListScope.section(key: String, title: Int, content: @Composable () -> Unit) {
    item(key = key) {
        Column {
            AwwalSectionTitle(
                text = stringResource(title),
                modifier = Modifier.semantics { heading() }
            )
            AwwalTonalGroup { content() }
        }
    }
}

private enum class Tone { Success, Warning, Error, Neutral }

@Composable
private fun TonePill(text: String, tone: Tone, modifier: Modifier = Modifier) {
    val semantic = LocalAwwalTokens.current.semantic
    val colors = MaterialTheme.colorScheme
    val (accent, container) = when (tone) {
        Tone.Success -> semantic.success to semantic.successContainer
        Tone.Warning -> semantic.warning to semantic.warningContainer
        Tone.Error -> colors.onErrorContainer to colors.errorContainer
        Tone.Neutral -> colors.onSurfaceVariant to colors.surfaceContainerHighest
    }
    AwwalStatusPill(text = text, accent = accent, containerColor = container, modifier = modifier)
}

@Composable
private fun InfoRow(
    headline: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    supporting: String? = null,
    secondLine: String? = null,
    secondLineColor: Color = Color.Unspecified,
    thirdLine: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    supportingMaxLines: Int = Int.MAX_VALUE
) {
    ListItem(
        modifier = modifier.heightIn(min = 56.dp),
        leadingContent = icon?.let { { AwwalIconContainer(icon = it) } },
        supportingContent = if (supporting != null || secondLine != null || thirdLine != null) {
            {
                Column {
                    supporting?.let {
                        // Wraps freely at large font scales; only URLs are capped (spec §6.6).
                        Text(
                            text = it,
                            maxLines = supportingMaxLines,
                            overflow = if (supportingMaxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis
                        )
                    }
                    secondLine?.let { Text(it, color = secondLineColor) }
                    thirdLine?.let { Text(it) }
                }
            }
        } else {
            null
        },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    ) {
        Text(headline, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun OverallCard(status: SystemStatusDto, stale: Boolean, now: Long) {
    val level = overallStatusOf(status.status)
    val semantic = LocalAwwalTokens.current.semantic
    val (label, icon, color) = when (level) {
        StatusLevel.Ok -> Triple(stringResource(R.string.system_status_ok), AwwalIcons.CheckCircle, semantic.success)
        StatusLevel.Degraded -> Triple(stringResource(R.string.system_status_degraded), AwwalIcons.Warning, semantic.warning)
        StatusLevel.Down -> Triple(stringResource(R.string.system_status_down), AwwalIcons.ErrorOutline, MaterialTheme.colorScheme.error)
        StatusLevel.Unknown -> Triple(stringResource(R.string.system_status_unknown), AwwalIcons.Info, MaterialTheme.colorScheme.outline)
    }
    val checked = parseInstantMillis(status.checkedAt)?.let { relativeLabel(it, now) }
    val stateText = stringResource(R.string.system_status_overall_state, label)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = LocalAwwalTokens.current.spacing.xs)
            .semantics(mergeDescendants = true) {
                // Changes only on refresh, so a polite live region does not chatter.
                liveRegion = LiveRegionMode.Polite
                stateDescription = stateText
            }
    ) {
        Row(
            modifier = Modifier.padding(LocalAwwalTokens.current.spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.md)
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(40.dp))
            Column {
                Text(label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                checked?.let {
                    Text(
                        text = stringResource(
                            if (stale) R.string.system_status_last_checked else R.string.system_status_checked_ago,
                            it
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun GatewaySection(status: SystemStatusDto, units: DurationUnits) {
    val gateway = status.gateway
    InfoRow(
        icon = AwwalIcons.Dns,
        headline = stringResource(R.string.system_status_version),
        supporting = stringResource(R.string.system_status_version_value, gateway.version, gateway.apiVersion)
    )
    AwwalGroupDivider()
    InfoRow(headline = stringResource(R.string.system_status_uptime), supporting = formatUptime(gateway.uptimeSeconds, units))
    AwwalGroupDivider()
    InfoRow(headline = stringResource(R.string.system_status_environment), supporting = gateway.environment)
    AwwalGroupDivider()
    InfoRow(headline = stringResource(R.string.system_status_node), supporting = gateway.nodeVersion)
    gateway.publicBaseUrl?.takeIf { it.isNotBlank() }?.let { url ->
        AwwalGroupDivider()
        InfoRow(headline = stringResource(R.string.system_status_public_url), supporting = url, supportingMaxLines = 2)
    }
    if (gateway.draining) {
        AwwalGroupDivider()
        InfoRow(
            headline = stringResource(R.string.system_status_draining),
            supporting = stringResource(R.string.system_status_draining_supporting),
            trailing = { TonePill(stringResource(R.string.system_status_draining), Tone.Warning) }
        )
    }
}

@Composable
private fun StoreSection(status: SystemStatusDto) {
    val store = status.store
    InfoRow(
        icon = AwwalIcons.Database,
        headline = when (store.kind.lowercase()) {
            "file" -> stringResource(R.string.system_status_store_file)
            "postgres", "postgresql", "pg" -> stringResource(R.string.system_status_store_postgres)
            else -> store.kind.ifBlank { stringResource(R.string.system_status_unknown) }
        },
        supporting = store.latencyMs?.let { stringResource(R.string.system_status_latency, it.toInt()) },
        trailing = {
            if (store.healthy) {
                TonePill(stringResource(R.string.system_status_healthy), Tone.Success)
            } else {
                TonePill(stringResource(R.string.system_status_unhealthy), Tone.Error)
            }
        }
    )
}

@Composable
private fun BridgesSection(bridges: List<SystemBridgeDto>, now: Long) {
    if (bridges.isEmpty()) {
        InfoRow(icon = AwwalIcons.Hub, headline = stringResource(R.string.system_status_no_bridges))
        return
    }
    bridges.forEachIndexed { index, bridge ->
        if (index > 0) AwwalGroupDivider()
        val parts = buildList {
            add(transportLabel(bridge.transport)?.let { stringResource(it) } ?: bridge.transport)
            bridge.latencyMs?.let { add(stringResource(R.string.system_status_ms, it.toInt())) }
            parseInstantMillis(bridge.checkedAt)?.let {
                add(stringResource(R.string.system_status_checked_relative, relativeLabel(it, now)))
            }
            if (bridge.cached) add(stringResource(R.string.system_status_cached))
        }.filter { it.isNotBlank() }
        val errorText = bridgeErrorLabel(bridge.errorCode)?.let { stringResource(it, bridge.errorCode.orEmpty()) }
        InfoRow(
            icon = AwwalIcons.Hub,
            headline = bridgeTypeLabel(bridge.type.ifBlank { bridge.id }),
            supporting = parts.joinToString(" · "),
            secondLine = errorText,
            secondLineColor = MaterialTheme.colorScheme.error,
            trailing = {
                when (bridgeHealthOf(bridge)) {
                    BridgeHealth.Disabled -> TonePill(stringResource(R.string.system_status_disabled), Tone.Neutral)
                    BridgeHealth.Healthy -> TonePill(stringResource(R.string.system_status_healthy), Tone.Success)
                    BridgeHealth.Unhealthy -> TonePill(stringResource(R.string.system_status_unhealthy), Tone.Error)
                    BridgeHealth.Unknown -> TonePill(stringResource(R.string.system_status_unknown), Tone.Neutral)
                }
            }
        )
    }
}

@Composable
private fun AgentsSection(status: SystemStatusDto) {
    if (status.agents.isEmpty()) {
        InfoRow(icon = AwwalIcons.SmartToy, headline = stringResource(R.string.system_status_no_agents))
        return
    }
    status.agents.forEachIndexed { index, agent ->
        if (index > 0) AwwalGroupDivider()
        InfoRow(
            icon = AwwalIcons.SmartToy,
            headline = agent.name.ifBlank { agent.agentId },
            // capabilities are summarised as a count (the Agents screen shows them in detail).
            supporting = stringResource(
                R.string.system_status_agent_supporting,
                agent.source,
                pluralStringResource(R.plurals.system_status_capabilities, agent.capabilities.size, agent.capabilities.size)
            ),
            trailing = {
                val tone = when (agentStatusSemantic(agent.status)) {
                    StatusSemantic.Positive -> Tone.Success
                    StatusSemantic.Negative -> Tone.Error
                    StatusSemantic.Pending -> Tone.Warning
                }
                TonePill(agentStatusLabel(agent.status), tone)
            }
        )
    }
}

@Composable
private fun StreamsSection(status: SystemStatusDto, units: DurationUnits) {
    val streams = status.streams
    InfoRow(
        headline = stringResource(R.string.system_status_streams_counts, streams.active, streams.detached, streams.retained),
        supporting = stringResource(
            R.string.system_status_streams_buffered,
            formatBytes(streams.bufferedBytes),
            formatBytes(streams.limits.totalBytes)
        )
    )
    AwwalGroupDivider()
    InfoRow(
        headline = stringResource(R.string.system_status_streams_limits_title),
        supporting = stringResource(
            R.string.system_status_streams_limits,
            formatWindow(streams.limits.detachGraceSeconds, units),
            formatWindow(streams.limits.retentionSeconds, units),
            formatWindow(streams.limits.retryMs / 1_000, units)
        )
    )
}

@Composable
private fun WebhooksSection(status: SystemStatusDto, now: Long) {
    val webhooks = status.webhooks
    if (!webhooks.enabled) {
        InfoRow(icon = AwwalIcons.Webhook, headline = stringResource(R.string.system_status_webhooks_off))
        return
    }
    InfoRow(
        icon = AwwalIcons.Webhook,
        headline = pluralStringResource(
            R.plurals.system_status_webhooks_endpoints,
            webhooks.endpoints,
            webhooks.enabledEndpoints,
            webhooks.endpoints
        )
    )
    AwwalGroupDivider()
    InfoRow(headline = stringResource(R.string.system_status_webhooks_pending, webhooks.pendingDeliveries))
    AwwalGroupDivider()
    InfoRow(
        headline = stringResource(R.string.system_status_webhooks_failed, webhooks.failedDeliveries24h),
        trailing = if (webhooks.failedDeliveries24h > 0) {
            { TonePill(webhooks.failedDeliveries24h.toString(), Tone.Warning) }
        } else {
            null
        }
    )
    AwwalGroupDivider()
    InfoRow(
        headline = parseInstantMillis(webhooks.lastDeliveryAt)?.let {
            stringResource(R.string.system_status_webhooks_last, relativeLabel(it, now))
        } ?: stringResource(R.string.system_status_webhooks_none)
    )
}

@Composable
private fun PluginsSection(plugins: List<SystemPluginDto>, now: Long) {
    if (plugins.isEmpty()) {
        InfoRow(icon = AwwalIcons.Extension, headline = stringResource(R.string.system_status_no_plugins))
        return
    }
    plugins.forEachIndexed { index, plugin ->
        if (index > 0) AwwalGroupDivider()
        val stats = plugin.stats
        val statsText = buildString {
            append(
                pluralStringResource(R.plurals.system_status_plugin_invocations, stats.invocations.toInt(), stats.invocations)
            )
            append(" · ")
            append(pluralStringResource(R.plurals.system_status_plugin_errors, stats.errors.toInt(), stats.errors))
            if (stats.errors > 0) {
                parseInstantMillis(stats.lastErrorAt)?.let {
                    append(" · ")
                    append(stringResource(R.string.system_status_plugin_last_error, relativeLabel(it, now)))
                }
            }
        }
        InfoRow(
            icon = AwwalIcons.Extension,
            headline = stringResource(R.string.system_status_plugin_title, plugin.name, plugin.version).trim(),
            supporting = plugin.hooks.takeIf { it.isNotEmpty() }?.let {
                stringResource(R.string.system_status_plugin_hooks, it.joinToString(", "))
            },
            secondLine = statsText,
            secondLineColor = if (stats.errors > 0) MaterialTheme.colorScheme.error else Color.Unspecified,
            thirdLine = pluginMetricLines(plugin.metrics).takeIf { it.isNotEmpty() }?.joinToString(" · "),
            trailing = {
                if (plugin.status == "loaded") {
                    TonePill(stringResource(R.string.system_status_loaded), Tone.Success)
                } else {
                    TonePill(plugin.status.ifBlank { stringResource(R.string.system_status_unknown) }, Tone.Neutral)
                }
            }
        )
    }
}

private fun rateLimitName(name: String): String = when {
    name.length <= 3 -> name.uppercase()
    else -> name.replace('-', ' ').replace('_', ' ').replaceFirstChar { it.uppercase() }
}

@Composable
private fun windowWords(seconds: Long): String = when {
    seconds > 0 && seconds % 3_600 == 0L ->
        pluralStringResource(R.plurals.duration_hours, (seconds / 3_600).toInt(), seconds / 3_600)
    seconds > 0 && seconds % 60 == 0L ->
        pluralStringResource(R.plurals.duration_minutes, (seconds / 60).toInt(), seconds / 60)
    else -> pluralStringResource(R.plurals.duration_seconds, seconds.toInt(), seconds)
}

@Composable
private fun RateLimitsSection(rateLimits: List<SystemRateLimitDto>, units: DurationUnits) {
    rateLimits.forEachIndexed { index, policy ->
        if (index > 0) AwwalGroupDivider()
        val name = rateLimitName(policy.name)
        val partition = stringResource(partitionLabel(policy.partition), policy.partition)
        val requests = pluralStringResource(R.plurals.system_status_requests, policy.limit, policy.limit)
        val visible = stringResource(
            R.string.system_status_rate_limit_value,
            requests,
            formatWindow(policy.windowSeconds, units),
            partition
        )
        val spoken = stringResource(
            R.string.system_status_rate_limit_value,
            requests,
            windowWords(policy.windowSeconds),
            partition
        )
        InfoRow(
            icon = if (index == 0) AwwalIcons.Speed else null,
            headline = name,
            supporting = visible,
            modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "$name: $spoken" }
        )
    }
}
