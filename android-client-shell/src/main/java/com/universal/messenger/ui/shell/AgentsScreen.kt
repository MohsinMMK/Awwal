package com.universal.messenger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.R
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.ui.theme.AdaptiveContentWidth
import com.universal.messenger.ui.theme.AwwalFormError
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.AwwalAppBarTitle
import com.universal.messenger.ui.theme.AwwalPullToRefreshBox
import com.universal.messenger.ui.theme.AwwalSectionTitle
import com.universal.messenger.ui.theme.AwwalTopAppBar
import com.universal.messenger.ui.theme.AwwalStatusBadge
import com.universal.messenger.ui.theme.AwwalTabLayout
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.ui.theme.awwalTabListPadding
import com.universal.messenger.ui.theme.themedAgentVisualIdentityFor
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentsScreen(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    onOpenChat: (agentId: String) -> Unit,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier
) {
    val refresh = uiState.agentsRefresh
    val onRefresh = { onIntent(ChatIntent.RefreshAgents) }
    val aliases = uiState.agentAliases
    // T5-F3: default agent first, then by display name.
    val agents = uiState.availableAgents.sortedWith(
        compareBy<AgentEntity> { it.agentId != uiState.defaultAgentId }
            .thenBy { agentDisplayName(it.agentId, it.name, aliases).lowercase() }
    )

    var detailsAgentId by rememberSaveable { mutableStateOf<String?>(null) }
    var lastSheetAgent by remember { mutableStateOf<AgentEntity?>(null) }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded)
    )
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val removal = uiState.agentRemoval
    // The ViewModel's removal serial only grows within a process (a gateway switch does not reset
    // it). Plain `remember`, not saveable: after process death the ViewModel starts again from 0,
    // and a restored value would hide the next removal. Entering composition starts from the
    // current serial, so an old "removed" snackbar is never replayed.
    var shownRemovalSerial by remember { mutableIntStateOf(removal?.completedSerial ?: 0) }
    val removedMessage = removal?.let { stringResource(R.string.agents_removed_snackbar, it.agentName) }

    LaunchedEffect(detailsAgentId) {
        detailsAgentId?.let { onIntent(ChatIntent.LoadAgentDetails(it)) }
    }
    val closeSheet: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) {
                detailsAgentId = null
                lastSheetAgent = null
                onIntent(ChatIntent.DismissAgentDetails)
            }
        }
    }
    // Successful removal: confirm with a snackbar (the sheet is closed by the effect below).
    LaunchedEffect(removal?.completedSerial) {
        val serial = removal?.completedSerial ?: return@LaunchedEffect
        if (serial > shownRemovalSerial) {
            shownRemovalSerial = serial
            removedMessage?.let { snackbarHostState.showSnackbar(it) }
        }
    }
    // The sheet's agent is gone. Removed from this sheet: close with the hide animation; this
    // does not depend on any serial, so it also works when the removal finished while Agents was
    // off screen. Removed elsewhere or a gateway switch: close at once.
    LaunchedEffect(detailsAgentId, uiState.availableAgents) {
        val id = detailsAgentId ?: return@LaunchedEffect
        if (uiState.availableAgents.none { it.agentId == id }) {
            if (removal?.agentId == id && !removal.inProgress && removal.error == null) {
                closeSheet()
            } else {
                detailsAgentId = null
                lastSheetAgent = null
                onIntent(ChatIntent.DismissAgentDetails)
            }
        }
    }

    AdaptiveContentWidth(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                AwwalTopAppBar(
                    title = { AwwalAppBarTitle(text = stringResource(R.string.agents_title)) },
                    includeStatusBarsPadding = includeStatusBarsPadding,
                    actions = {
                        // T5-F2: visible single-pointer alternative to pull to refresh (WCAG 2.5.7).
                        val refreshLabel = stringResource(R.string.agents_refresh)
                        AwwalTooltip(label = refreshLabel) {
                            IconButton(onClick = onRefresh, enabled = !refresh.refreshing) {
                                Icon(AwwalIcons.Refresh, contentDescription = refreshLabel)
                            }
                        }
                    }
                )
                AwwalPullToRefreshBox(
                    isRefreshing = refresh.refreshing,
                    onRefresh = onRefresh,
                    // Below the app bar, so the pull indicator starts under the header.
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("agents-pull-refresh")
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                start = AwwalTabLayout.horizontalPadding,
                                end = AwwalTabLayout.horizontalPadding,
                                top = AwwalTabLayout.topPadding
                            ),
                        contentPadding = awwalTabListPadding(bottomPadding),
                        verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.xxs)
                    ) {
                        item(key = "header") {
                            Text(
                                text = stringResource(R.string.agents_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(
                                    start = LocalAwwalTokens.current.spacing.xs,
                                    bottom = AwwalTabLayout.sectionSpacing
                                )
                            )
                        }

                        refresh.error?.let { message ->
                            item(key = "agents-refresh-error") {
                                AgentsRefreshError(message = message, onRetry = onRefresh)
                            }
                        }

                        if (agents.isEmpty()) {
                            item(key = "empty") {
                                AgentsEmptyState(
                                    gatewayStatus = uiState.gatewayConnectionStatus,
                                    modifier = Modifier.heightIn(min = 360.dp)
                                )
                            }
                        } else {
                            item(key = "section") { AwwalSectionTitle(text = stringResource(R.string.agents_connected_section)) }
                            itemsIndexed(agents, key = { _, agent -> agent.agentId }) { index, agent ->
                                AgentListRow(
                                    agent = agent,
                                    displayName = agentDisplayName(agent.agentId, agent.name, aliases),
                                    isDefault = agent.agentId == uiState.defaultAgentId,
                                    index = index,
                                    count = agents.size,
                                    onClick = {
                                        lastSheetAgent = agent
                                        detailsAgentId = agent.agentId
                                    },
                                    modifier = Modifier.animateItem()
                                )
                            }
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

    val sheetAgent = detailsAgentId?.let { id ->
        uiState.availableAgents.firstOrNull { it.agentId == id } ?: lastSheetAgent?.takeIf { it.agentId == id }
    }
    if (sheetAgent != null) {
        AgentDetailsSheet(
            agent = sheetAgent,
            details = uiState.agentDetails?.takeIf { it.agentId == sheetAgent.agentId },
            isDefault = sheetAgent.agentId == uiState.defaultAgentId,
            alias = aliases[sheetAgent.agentId],
            refresh = refresh,
            canRemove = !uiState.gatewayUsesDeviceCredential,
            removal = removal,
            sheetState = sheetState,
            onIntent = onIntent,
            onOpenChat = {
                val id = sheetAgent.agentId
                closeSheet()
                onOpenChat(id)
            },
            onDismiss = {
                detailsAgentId = null
                lastSheetAgent = null
                onIntent(ChatIntent.DismissAgentDetails)
            }
        )
    }
}

/** T5-F3: one agent as a Material segmented list row; tapping opens the details sheet. */
@Composable
internal fun AgentListRow(
    agent: AgentEntity,
    displayName: String,
    isDefault: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val identity = themedAgentVisualIdentityFor(agent.agentId, agent.name)
    val semantic = agentStatusSemantic(agent.status)
    val statusLabel = agentStatusLabel(agent.status)
    val statusState = stringResource(R.string.agents_status_state, statusLabel)
    val defaultState = stringResource(R.string.agents_default_state)
    val description = agent.description.ifBlank { stringResource(R.string.agents_no_description) }
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = modifier
            .fillMaxWidth()
            .testTag("agent-row-${agent.agentId}")
            .semantics {
                stateDescription = if (isDefault) "$statusState. $defaultState" else statusState
            },
        leadingContent = {
            AwwalStatusBadge(
                containerColor = semantic.accent(),
                borderColor = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Surface(
                    modifier = Modifier.size(AwwalTabLayout.avatarSize),
                    shape = CircleShape,
                    color = identity.container,
                    contentColor = identity.accent
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = identity.initials,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        supportingContent = {
            Text(
                text = "$description · $statusLabel",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingContent = if (isDefault) {
            { Icon(AwwalIcons.StarFilled, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
        } else {
            null
        }
    ) {
        Text(
            text = displayName,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** T5-F2: inline refresh failure; cached agents stay visible below it. */
@Composable
private fun AgentsRefreshError(message: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { error(message) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.sm)
    ) {
        AwwalFormError(
            message = message,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
    }
}

@Composable
private fun AgentsEmptyState(
    gatewayStatus: GatewayConnectionStatus,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAwwalTokens.current
    val statusLabel = when (gatewayStatus) {
        GatewayConnectionStatus.Online -> stringResource(R.string.agents_gateway_online_empty)
        GatewayConnectionStatus.Checking -> stringResource(R.string.agents_gateway_checking)
        GatewayConnectionStatus.NeedsReconnect -> stringResource(R.string.conn_needs_reconnect_title)
        GatewayConnectionStatus.Offline -> stringResource(R.string.agents_gateway_offline)
        GatewayConnectionStatus.Unknown -> stringResource(R.string.agents_gateway_unknown)
    }
    val statusColor = when (gatewayStatus) {
        GatewayConnectionStatus.Online -> LocalAwwalTokens.current.semantic.success
        GatewayConnectionStatus.Offline,
        GatewayConnectionStatus.NeedsReconnect -> MaterialTheme.colorScheme.error
        GatewayConnectionStatus.Checking,
        GatewayConnectionStatus.Unknown -> MaterialTheme.colorScheme.outline
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = tokens.spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(
            space = tokens.spacing.sm,
            alignment = Alignment.CenterVertically
        )
    ) {
        AwwalNetworkMotif()
        Text(
            text = stringResource(R.string.agents_empty_title),
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )
        Text(
            text = stringResource(R.string.agents_empty_message),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxWidth(0.82f),
            textAlign = TextAlign.Center
        )
        AwwalStatusLine(label = statusLabel, indicatorColor = statusColor)
    }
}
