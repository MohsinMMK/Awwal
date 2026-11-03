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
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    onRefresh: () -> Unit = {},
    /** T5-F3: agentId → phone-local alias. */
    agentAliases: Map<String, String> = emptyMap(),
    /** T4-F2: show "Add to Home screen" in the row menu (launcher supports pinning). */
    canPinShortcuts: Boolean = false,
    onPinConversationShortcut: (AgentInboxSummary) -> Unit = {}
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
    // T5-F1: archive Undo. Each Undo captures its own row identity and target state; a new
    // archive dismisses the previous snackbar first (only one snackbar at a time).
    val scope = rememberCoroutineScope()
    val archivedMessage = stringResource(R.string.home_archived_snackbar)
    val unarchivedMessage = stringResource(R.string.home_unarchived_snackbar)
    val undoLabel = stringResource(R.string.home_undo)
    val archiveWithUndo: (AgentInboxSummary, Boolean) -> Unit = { summary, archived ->
        onIntent(ChatIntent.SetSessionArchived(summary.agentId, summary.sessionId, archived))
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = if (archived) archivedMessage else unarchivedMessage,
                actionLabel = undoLabel,
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                onIntent(ChatIntent.SetSessionArchived(summary.agentId, summary.sessionId, !archived))
            }
        }
    }
    // Show each failure once: the ViewModel keeps the last error until the next refresh, so a
    // Home that re-enters composition (back from a chat, tab switch, rotation, layout change)
    // starts from the current serial instead of replaying it. Plain `remember`, not saveable:
    // the ViewModel serial restarts after process death and a saved value could hide new errors.
    var shownRefreshErrorSerial by remember { mutableIntStateOf(refreshErrorSerial) }
    LaunchedEffect(refreshErrorSerial) {
        // A gateway switch resets the ViewModel's refresh state (serial back to 0).
        if (refreshErrorSerial < shownRefreshErrorSerial) shownRefreshErrorSerial = refreshErrorSerial
        if (refreshErrorSerial > shownRefreshErrorSerial && latestRefreshError != null) {
            shownRefreshErrorSerial = refreshErrorSerial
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
                                InboxSwipeRow(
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
                                    onArchive = { archived -> archiveWithUndo(summary, archived) },
                                    displayName = agentDisplayName(summary.agentId, summary.agentName, agentAliases),
                                    modifier = Modifier.animateItem(),
                                    onPinShortcut = if (canPinShortcuts) {
                                        { onPinConversationShortcut(summary) }
                                    } else {
                                        null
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

/**
 * T5-F1: inbox row with swipe actions. Start→end toggles Pin (disabled in Archived, where pinning
 * has no visible effect); end→start archives or unarchives. Uses the non-deprecated `onDismiss`
 * path (1.5.0-beta02 deprecates `confirmValueChange`). The same actions are always exposed as
 * accessibility custom actions (WCAG 2.5.7) and in the overflow menu.
 */
@Composable
internal fun InboxSwipeRow(
    summary: AgentInboxSummary,
    index: Int,
    count: Int,
    onOpenChat: (agentId: String, sessionId: String) -> Unit,
    onPin: (Boolean) -> Unit,
    onArchive: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    displayName: String = summary.agentName,
    /** T4-F2: "Add to Home screen"; null hides the menu item. */
    onPinShortcut: (() -> Unit)? = null
) {
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    // Not rememberSwipeToDismissBoxState: it is rememberSaveable and LazyColumn keeps saved state
    // for removed keys, so an undone row could come back still dismissed (invisible).
    val state = remember(summary.agentId, summary.sessionId) {
        SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold)
    }
    val rowScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentSummary by rememberUpdatedState(summary)
    val currentOnPin by rememberUpdatedState(onPin)
    val currentOnArchive by rememberUpdatedState(onArchive)

    // Reconcile after Undo or a Room update of the flags.
    LaunchedEffect(summary.pinned, summary.archived) {
        if (state.currentValue != SwipeToDismissBoxValue.Settled) {
            state.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.targetValue }.collect { target ->
            if (target != SwipeToDismissBoxValue.Settled) {
                haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
            }
        }
    }
    // Stable identity: SwipeToDismissBox keys its dismissal effect on this lambda.
    val onDismiss: (SwipeToDismissBoxValue) -> Unit = remember(state) {
        { direction ->
            when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    currentOnPin(!currentSummary.pinned)
                    rowScope.launch { state.reset() }
                }
                SwipeToDismissBoxValue.EndToStart -> {
                    currentOnArchive(!currentSummary.archived)
                    // If the row is still here (e.g. the gateway is switching and the write was
                    // refused), bring it back. When it left the list this scope is cancelled.
                    rowScope.launch {
                        delay(500)
                        if (state.currentValue != SwipeToDismissBoxValue.Settled) state.reset()
                    }
                }
                SwipeToDismissBoxValue.Settled -> Unit
            }
        }
    }

    val pinLabel = stringResource(if (summary.pinned) R.string.home_swipe_unpin else R.string.home_swipe_pin)
    val archiveLabel = stringResource(
        if (summary.archived) R.string.home_swipe_unarchive else R.string.home_swipe_archive
    )
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = !summary.archived,
        enableDismissFromEndToStart = true,
        onDismiss = onDismiss,
        modifier = modifier.testTag("inbox-row-${summary.agentId}:${summary.sessionId}"),
        backgroundContent = {
            InboxSwipeBackground(
                direction = state.dismissDirection,
                progress = state.progress,
                shape = ListItemDefaults.segmentedShapes(index = index, count = count).shape,
                pinLabel = pinLabel,
                pinned = summary.pinned,
                archiveLabel = archiveLabel,
                archived = summary.archived
            )
        }
    ) {
        SummaryRow(
            summary = summary,
            index = index,
            count = count,
            onOpenChat = onOpenChat,
            onPin = onPin,
            onArchive = onArchive,
            displayName = displayName,
            onPinShortcut = onPinShortcut,
            // WCAG 2.5.7 alternative to swiping. SwipeToDismissBox's root has no semantics of its
            // own, so the actions go on the merged, focusable list item TalkBack actually focuses.
            customActions = buildList {
                if (!summary.archived) {
                    add(CustomAccessibilityAction(pinLabel) { onPin(!summary.pinned); true })
                }
                add(CustomAccessibilityAction(archiveLabel) { onArchive(!summary.archived); true })
            }
        )
    }
}

@Composable
private fun InboxSwipeBackground(
    direction: SwipeToDismissBoxValue,
    progress: Float,
    shape: androidx.compose.ui.graphics.Shape,
    pinLabel: String,
    pinned: Boolean,
    archiveLabel: String,
    archived: Boolean
) {
    if (direction == SwipeToDismissBoxValue.Settled) return
    val colors = MaterialTheme.colorScheme
    val (target, onTarget) = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        shape = shape,
        color = lerp(colors.surfaceContainer, target, progress.coerceIn(0f, 1f)),
        contentColor = onTarget
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = LocalAwwalTokens.current.spacing.lg),
            contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) {
                Alignment.CenterStart
            } else {
                Alignment.CenterEnd
            }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.xs)
            ) {
                val (icon, label) = if (direction == SwipeToDismissBoxValue.StartToEnd) {
                    (if (pinned) AwwalIcons.PushPinOff else AwwalIcons.PushPin) to pinLabel
                } else {
                    (if (archived) AwwalIcons.Unarchive else AwwalIcons.Archive) to archiveLabel
                }
                Icon(icon, contentDescription = null)
                Text(text = label, style = MaterialTheme.typography.labelLarge)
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
    onArchive: (Boolean) -> Unit,
    displayName: String = summary.agentName,
    onPinShortcut: (() -> Unit)? = null,
    customActions: List<CustomAccessibilityAction> = emptyList()
) {
    val identity = themedAgentVisualIdentityFor(summary.agentId, summary.agentName)
    val statusLabel = agentStatusLabel(summary.agentStatus)
    val statusAccent = agentStatusSemantic(summary.agentStatus).accent()
    val previewText = summary.previewText.ifBlank { "Ready to chat" }
    val displayPreview = when {
        previewText.equals(summary.agentDescription, ignoreCase = true) ->
            "Ready to resume this conversation."
        else -> previewText
    }
    var menuOpen by rememberSaveable(summary.agentId, summary.sessionId) { mutableStateOf(false) }
    val pinnedLabel = stringResource(R.string.home_state_pinned)
    val archivedLabel = stringResource(R.string.home_state_archived)
    val actionsLabel = stringResource(R.string.home_conversation_actions)
    SegmentedListItem(
        onClick = { onOpenChat(summary.agentId, summary.sessionId) },
        onLongClick = { menuOpen = true },
        onLongClickLabel = actionsLabel,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer
        ),
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                if (customActions.isNotEmpty()) this.customActions = customActions
                stateDescription = buildString {
                    append("Agent status: $statusLabel")
                    if (summary.unreadCount > 0) {
                        append(". ${summary.unreadCount} unread")
                    }
                    if (summary.pinned) append(". $pinnedLabel")
                    if (summary.archived) append(". $archivedLabel")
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
                        AwwalStatusPill(text = pinnedLabel, accent = MaterialTheme.colorScheme.primary)
                    }
                    if (summary.archived) {
                        AwwalStatusPill(text = archivedLabel, accent = MaterialTheme.colorScheme.onSurfaceVariant)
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
                AwwalTooltip(label = actionsLabel) {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(AwwalIcons.MoreHoriz, contentDescription = actionsLabel)
                    }
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (!summary.archived) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (summary.pinned) R.string.home_swipe_unpin else R.string.home_swipe_pin
                                    )
                                )
                            },
                            onClick = {
                                onPin(!summary.pinned)
                                menuOpen = false
                            },
                            leadingIcon = {
                                Icon(
                                    if (summary.pinned) AwwalIcons.PushPinOff else AwwalIcons.PushPin,
                                    contentDescription = null
                                )
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (summary.archived) R.string.home_swipe_unarchive else R.string.home_swipe_archive
                                )
                            )
                        },
                        onClick = {
                            onArchive(!summary.archived)
                            menuOpen = false
                        },
                        leadingIcon = {
                            Icon(
                                if (summary.archived) AwwalIcons.Unarchive else AwwalIcons.Archive,
                                contentDescription = null
                            )
                        }
                    )
                    if (onPinShortcut != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_add_to_home_screen)) },
                            onClick = {
                                onPinShortcut()
                                menuOpen = false
                            },
                            leadingIcon = { Icon(AwwalIcons.AppShortcut, contentDescription = null) }
                        )
                    }
                }
            }
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = displayName,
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
