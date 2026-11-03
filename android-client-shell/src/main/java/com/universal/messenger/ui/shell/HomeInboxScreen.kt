package com.universal.messenger.ui.shell

import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedListItem
import com.universal.messenger.ui.theme.AwwalIcons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.R
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.model.InboxFilter
import com.universal.messenger.model.sessionSourceLabel
import com.universal.messenger.ui.theme.AdaptiveContentWidth
import com.universal.messenger.ui.theme.AwwalStatusBadge
import com.universal.messenger.ui.theme.AwwalPullToRefreshBox
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.ui.theme.AwwalSectionLabel
import com.universal.messenger.ui.theme.AwwalStatusPill
import com.universal.messenger.ui.theme.AwwalTabLayout
import com.universal.messenger.ui.theme.AwwalTabListPadding
import com.universal.messenger.ui.theme.themedAgentVisualIdentityFor
import com.universal.messenger.ui.update.AwwalUpdateBanner
import com.universal.messenger.ui.update.UpdateUiBindings
import com.universal.messenger.viewmodel.ChatIntent

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeInboxScreen(
    summaries: List<AgentInboxSummary>,
    inboxSearchQuery: String,
    inboxFilter: InboxFilter,
    onIntent: (ChatIntent) -> Unit,
    onOpenChat: (agentId: String, sessionId: String) -> Unit,
    hasConnectedAgents: Boolean,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier,
    updateBindings: UpdateUiBindings = UpdateUiBindings(),
    /** T6-F3: connection banner slot, below the top bar and filters, outside any pull gesture. */
    connectionBanner: @Composable () -> Unit = {},
    /** T5-F2: Home refresh state ([ChatUiState.inboxRefresh]). */
    isRefreshing: Boolean = false,
    refreshErrorSerial: Int = 0,
    refreshError: String? = null,
    onRefresh: () -> Unit = {}
) {
    var searchExpanded by rememberSaveable { mutableStateOf(inboxSearchQuery.isNotBlank()) }
    val focusRequester = androidx.compose.runtime.remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val closeSearch = {
        onIntent(ChatIntent.SetInboxSearchQuery(""))
        searchExpanded = false
        focusManager.clearFocus()
        keyboardController?.hide()
        Unit
    }

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    BackHandler(enabled = searchExpanded, onBack = closeSearch)

    // One host for every Home snackbar (refresh failures, archive Undo): only one shows at a time.
    val snackbarHostState = remember { SnackbarHostState() }
    val retryLabel = stringResource(R.string.common_retry)
    val latestRefreshError = refreshError?.let { stringResource(R.string.home_refresh_failed, it) }
    val currentOnRefresh by rememberUpdatedState(onRefresh)
    LaunchedEffect(refreshErrorSerial) {
        if (refreshErrorSerial > 0 && latestRefreshError != null) {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = latestRefreshError,
                actionLabel = retryLabel,
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) currentOnRefresh()
        }
    }

    AdaptiveContentWidth(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                HomeTopBar(
                    searchExpanded = searchExpanded,
                    searchQuery = inboxSearchQuery,
                    includeStatusBarsPadding = includeStatusBarsPadding,
                    onSearchClick = { searchExpanded = true },
                    onSearchQueryChange = { onIntent(ChatIntent.SetInboxSearchQuery(it)) },
                    onSearchSubmitted = {
                        keyboardController?.hide()
                    },
                    onCloseSearch = closeSearch,
                    searchFocusRequester = focusRequester,
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh
                )

                AwwalUpdateBanner(
                    bindings = updateBindings,
                    modifier = Modifier.padding(
                        horizontal = AwwalTabLayout.horizontalPadding,
                        vertical = LocalAwwalTokens.current.spacing.xs
                    )
                )

                HomeInboxFilterBar(
                    selectedFilter = inboxFilter,
                    onFilterSelected = { filter ->
                        onIntent(ChatIntent.SetInboxFilter(filter))
                    },
                    modifier = Modifier.padding(
                        horizontal = AwwalTabLayout.horizontalPadding,
                        vertical = LocalAwwalTokens.current.spacing.xs
                    )
                )

                Box(modifier = Modifier.padding(horizontal = AwwalTabLayout.horizontalPadding)) {
                    connectionBanner()
                }

                AwwalPullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("home-pull-refresh")
                ) {
                    if (summaries.isEmpty()) {
                        HomeEmptyInboxCanvas(
                            inboxSearchQuery = inboxSearchQuery,
                            inboxFilter = inboxFilter,
                            hasConnectedAgents = hasConnectedAgents,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = AwwalTabLayout.horizontalPadding,
                                    end = AwwalTabLayout.horizontalPadding,
                                    bottom = bottomPadding
                                )
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = AwwalTabLayout.horizontalPadding,
                                    end = AwwalTabLayout.horizontalPadding,
                                    bottom = bottomPadding
                                ),
                            contentPadding = AwwalTabListPadding,
                            verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.xxs)
                        ) {
                            item { AwwalSectionLabel(text = "Chats") }
                            itemsIndexed(
                                items = summaries,
                                key = { _, summary -> "${summary.agentId}:${summary.sessionId}" }
                            ) { index, summary ->
                                SummaryRow(
                                    summary = summary,
                                    index = index,
                                    count = summaries.size,
                                    onOpenChat = onOpenChat,
                                    onPin = { pinned ->
                                        onIntent(
                                            ChatIntent.SetSessionPinned(
                                                summary.agentId,
                                                summary.sessionId,
                                                pinned
                                            )
                                        )
                                    },
                                    onArchive = { archived ->
                                        onIntent(
                                            ChatIntent.SetSessionArchived(
                                                summary.agentId,
                                                summary.sessionId,
                                                archived
                                            )
                                        )
                                    }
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(
    searchExpanded: Boolean,
    searchQuery: String,
    includeStatusBarsPadding: Boolean,
    onSearchClick: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmitted: () -> Unit,
    onCloseSearch: () -> Unit,
    searchFocusRequester: FocusRequester,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val noInsets = WindowInsets(0, 0, 0, 0)

    TopAppBar(
        title = {
            if (searchExpanded) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text(stringResource(R.string.home_search_chats)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    AwwalIcons.Close,
                                    contentDescription = stringResource(R.string.home_clear_search)
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(searchFocusRequester),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmitted() })
                )
            } else {
                Text(
                    text = stringResource(R.string.app_name),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        navigationIcon = {
            if (searchExpanded) {
                val closeSearchLabel = stringResource(R.string.home_close_search)
                AwwalTooltip(label = closeSearchLabel) {
                    IconButton(onClick = onCloseSearch) {
                        Icon(
                            AwwalIcons.ArrowBack,
                            contentDescription = closeSearchLabel
                        )
                    }
                }
            }
        },
        actions = {
            if (!searchExpanded) {
                // T5-F2: visible single-pointer alternative to pull to refresh (WCAG 2.5.7).
                val refreshLabel = stringResource(R.string.home_refresh_chats)
                AwwalTooltip(label = refreshLabel) {
                    IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                        Icon(AwwalIcons.Refresh, contentDescription = refreshLabel)
                    }
                }
                val searchLabel = stringResource(R.string.home_search_chats)
                AwwalTooltip(label = searchLabel) {
                    IconButton(onClick = onSearchClick) {
                        Icon(
                            AwwalIcons.Search,
                            contentDescription = searchLabel
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        windowInsets = if (includeStatusBarsPadding) TopAppBarDefaults.windowInsets else noInsets
    )
}

@Composable
private fun HomeInboxFilterBar(
    selectedFilter: InboxFilter,
    onFilterSelected: (InboxFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        InboxFilter.entries.forEachIndexed { index, filter ->
            val description = homeFilterContentDescription(filter)
            SegmentedButton(
                selected = selectedFilter == filter,
                onClick = { onFilterSelected(filter) },
                shape = SegmentedButtonDefaults.itemShape(
                    index = index,
                    count = InboxFilter.entries.size
                ),
                modifier = Modifier.semantics { contentDescription = description },
                label = { Text(homeFilterLabel(filter)) }
            )
        }
    }
}

@Composable
private fun homeFilterLabel(filter: InboxFilter): String = when (filter) {
    InboxFilter.All -> stringResource(R.string.home_filter_all_short)
    InboxFilter.Pinned -> stringResource(R.string.home_filter_pinned_short)
    InboxFilter.Archived -> stringResource(R.string.home_filter_archived_short)
}

@Composable
private fun homeFilterContentDescription(filter: InboxFilter): String = when (filter) {
    InboxFilter.All -> stringResource(R.string.home_filter_all)
    InboxFilter.Pinned -> stringResource(R.string.home_filter_pinned)
    InboxFilter.Archived -> stringResource(R.string.home_filter_archived)
}

@Composable
private fun HomeEmptyInboxCanvas(
    inboxSearchQuery: String,
    inboxFilter: InboxFilter,
    hasConnectedAgents: Boolean,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAwwalTokens.current
    val isFiltered = inboxSearchQuery.isNotBlank() || inboxFilter != InboxFilter.All
    val title = when {
        isFiltered -> stringResource(R.string.home_no_results_title)
        else -> stringResource(R.string.home_empty_title)
    }
    val message = when {
        isFiltered -> stringResource(R.string.home_no_results_message)
        hasConnectedAgents -> stringResource(R.string.home_empty_with_agent)
        else -> stringResource(R.string.home_empty_without_agent)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = tokens.spacing.md)
    ) {
        val showArtwork = !isFiltered &&
            maxHeight >= 420.dp &&
            LocalDensity.current.fontScale < 1.5f
        // Fills the pull area and always scrolls, so pull to refresh works on the empty canvas.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = tokens.spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm, Alignment.CenterVertically)
        ) {
            if (showArtwork) {
                AwwalNetworkMotif()
                Spacer(modifier = Modifier.height(tokens.spacing.xs))
            }
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth(0.82f),
                textAlign = TextAlign.Center
            )
            if (!isFiltered) {
                AwwalStatusLine(
                    label = if (hasConnectedAgents) {
                        stringResource(R.string.home_empty_agent_ready)
                    } else {
                        stringResource(R.string.home_empty_no_agents)
                    },
                    indicatorColor = if (hasConnectedAgents) {
                        LocalAwwalTokens.current.semantic.success
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                )
            }
        }
    }
}

@Composable
internal fun SummaryRow(
    summary: AgentInboxSummary,
    index: Int,
    count: Int,
    onOpenChat: (agentId: String, sessionId: String) -> Unit,
    onPin: (Boolean) -> Unit,
    onArchive: (Boolean) -> Unit
) {
    val identity = themedAgentVisualIdentityFor(summary.agentId, summary.agentName)
    val normalizedStatus = summary.agentStatus.trim().lowercase()
    val statusLabel = summary.agentStatus.ifBlank { "Unknown" }.replaceFirstChar { it.uppercaseChar() }
    val statusAccent = when (normalizedStatus) {
        "connected", "online", "ready" -> LocalAwwalTokens.current.semantic.success
        "offline", "error", "failed" -> MaterialTheme.colorScheme.error
        else -> LocalAwwalTokens.current.semantic.warning
    }
    val previewText = summary.previewText.ifBlank { "Ready to chat" }
    val displayPreview = when {
        previewText.equals(summary.agentDescription, ignoreCase = true) ->
            "Ready to resume this conversation."
        else -> previewText
    }
    var menuOpen by rememberSaveable(summary.agentId, summary.sessionId) { mutableStateOf(false) }
    SegmentedListItem(
        onClick = { onOpenChat(summary.agentId, summary.sessionId) },
        onLongClick = { menuOpen = true },
        onLongClickLabel = "Conversation actions",
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                stateDescription = buildString {
                    append("Agent status: $statusLabel")
                    if (summary.unreadCount > 0) {
                        append(". ${summary.unreadCount} unread")
                    }
                }
            },
        leadingContent = {
            AwwalStatusBadge(
                containerColor = if (summary.unreadCount > 0) {
                    MaterialTheme.colorScheme.primary
                } else {
                    statusAccent
                },
                count = summary.unreadCount,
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
            Column(verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.xxs)) {
                Row(horizontalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.xs)) {
                    AwwalStatusPill(
                        text = sessionSourceLabel(summary.source),
                        accent = MaterialTheme.colorScheme.primary
                    )
                    if (summary.pinned) {
                        AwwalStatusPill(text = "Pinned", accent = MaterialTheme.colorScheme.primary)
                    }
                    if (summary.archived) {
                        AwwalStatusPill(text = "Archived", accent = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text(
                    text = displayPreview,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        trailingContent = {
            Box {
                AwwalTooltip(label = "Conversation actions") {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(AwwalIcons.MoreHoriz, contentDescription = "Conversation actions")
                    }
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(if (summary.pinned) "Unpin" else "Pin") },
                        onClick = {
                            onPin(!summary.pinned)
                            menuOpen = false
                        },
                        leadingIcon = { Icon(AwwalIcons.PushPin, contentDescription = null) }
                    )
                    DropdownMenuItem(
                        text = { Text(if (summary.archived) "Unarchive" else "Archive") },
                        onClick = {
                            onArchive(!summary.archived)
                            menuOpen = false
                        },
                        leadingIcon = { Icon(AwwalIcons.Archive, contentDescription = null) }
                    )
                }
            }
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = summary.agentName,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = formatInboxTime(summary.lastActivityAt),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
