package com.universal.messenger.ui.shell

import android.content.ClipData
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons

import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.BuildConfig
import com.universal.messenger.R
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.model.InboxFilter
import com.universal.messenger.model.filterInboxSummaries
import com.universal.messenger.model.sessionSourceLabel
import com.universal.messenger.ui.theme.AdaptiveContentWidth
import com.universal.messenger.ui.theme.AwwalStatusBadge
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.agents.AgentProfileSelector
import com.universal.messenger.ui.agents.toAgentPickerModel
import com.universal.messenger.ui.chat.ChatIntegrationRoute
import com.universal.messenger.ui.onboarding.OnboardingWizardDialog
import com.universal.messenger.ui.settings.SettingsScreen
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.HermesGroupCard
import com.universal.messenger.ui.theme.HermesInsetDivider
import com.universal.messenger.ui.theme.HermesPageHeader
import com.universal.messenger.ui.theme.HermesRevealChip
import com.universal.messenger.ui.theme.HermesSectionLabel
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.HermesTabLayout
import com.universal.messenger.ui.theme.HermesTabListPadding
import com.universal.messenger.ui.theme.HermesTertiaryAction
import com.universal.messenger.ui.theme.hermesOutlinedFieldColors
import com.universal.messenger.ui.theme.themedAgentVisualIdentityFor
import com.universal.messenger.ui.theme.QuietWarning
import com.universal.messenger.ui.update.AwwalUpdateBanner
import com.universal.messenger.ui.update.UpdateUiBindings
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.VaultPairingTokenUi
import java.text.DateFormat
import java.util.Date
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
    updateBindings: UpdateUiBindings = UpdateUiBindings(),
    modifier: Modifier = Modifier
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

    AdaptiveContentWidth(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            HomeTopBar(
                searchExpanded = searchExpanded,
                searchQuery = inboxSearchQuery,
                includeStatusBarsPadding = includeStatusBarsPadding,
                onSearchClick = { searchExpanded = true },
                onSearchQueryChange = { onIntent(ChatIntent.SetInboxSearchQuery(it)) },
                onSearchSubmitted = {
                    keyboardController?.hide()
                    Unit
                },
                onCloseSearch = closeSearch,
                searchFocusRequester = focusRequester
            )

            AwwalUpdateBanner(
                bindings = updateBindings,
                modifier = Modifier.padding(
                    horizontal = HermesTabLayout.horizontalPadding,
                    vertical = LocalHermesTokens.current.spacing.xs
                )
            )

            HomeInboxFilterBar(
                selectedFilter = inboxFilter,
                onFilterSelected = { filter ->
                    onIntent(ChatIntent.SetInboxFilter(filter))
                },
                modifier = Modifier.padding(
                    horizontal = HermesTabLayout.horizontalPadding,
                    vertical = LocalHermesTokens.current.spacing.xs
                )
            )

            if (summaries.isEmpty()) {
                HomeEmptyInboxCanvas(
                    inboxSearchQuery = inboxSearchQuery,
                    inboxFilter = inboxFilter,
                    hasConnectedAgents = hasConnectedAgents,
                    modifier = Modifier
                        .weight(1f)
                        .padding(
                            start = HermesTabLayout.horizontalPadding,
                            end = HermesTabLayout.horizontalPadding,
                            bottom = bottomPadding
                        )
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .padding(
                            start = HermesTabLayout.horizontalPadding,
                            end = HermesTabLayout.horizontalPadding,
                            bottom = bottomPadding
                        ),
                    contentPadding = HermesTabListPadding,
                    verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xxs)
                ) {
                    item { HermesSectionLabel(text = "Chats") }
                    itemsIndexed(
                        items = summaries,
                        key = { _, summary -> "${summary.agentId}:${summary.sessionId}" }
                    ) { index, summary ->
                        SummaryRow(
                            summary = summary,
                            containerShape = summarySegmentShape(index, summaries.size),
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
    searchFocusRequester: FocusRequester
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
                                    Icons.Filled.Close,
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
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = closeSearchLabel
                        )
                    }
                }
            }
        },
        actions = {
            if (!searchExpanded) {
                val searchLabel = stringResource(R.string.home_search_chats)
                AwwalTooltip(label = searchLabel) {
                    IconButton(onClick = onSearchClick) {
                        Icon(
                            Icons.Filled.Search,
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
    val tokens = LocalHermesTokens.current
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
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = tokens.spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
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
                        LocalHermesTokens.current.semantic.success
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
    containerShape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.extraLarge,
    onOpenChat: (agentId: String, sessionId: String) -> Unit,
    onPin: (Boolean) -> Unit,
    onArchive: (Boolean) -> Unit
) {
    val identity = themedAgentVisualIdentityFor(summary.agentId, summary.agentName)
    val normalizedStatus = summary.agentStatus.trim().lowercase()
    val statusLabel = summary.agentStatus.ifBlank { "Unknown" }.replaceFirstChar { it.uppercaseChar() }
    val statusAccent = when (normalizedStatus) {
        "connected", "online", "ready" -> LocalHermesTokens.current.semantic.success
        "offline", "error", "failed" -> LocalHermesTokens.current.semantic.danger
        else -> LocalHermesTokens.current.semantic.warning
    }
    val previewText = summary.previewText.ifBlank { "Ready to chat" }
    val displayPreview = when {
        previewText.equals(summary.agentDescription, ignoreCase = true) ->
            "Ready to resume this conversation."
        else -> previewText
    }
    Surface(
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
        shape = containerShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        onClick = { onOpenChat(summary.agentId, summary.sessionId) }
    ) {
    Row(
        modifier = Modifier.padding(
            horizontal = LocalHermesTokens.current.spacing.md,
            vertical = LocalHermesTokens.current.spacing.sm
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
    ) {
        AwwalStatusBadge(
            containerColor = if (summary.unreadCount > 0) {
                MaterialTheme.colorScheme.primary
            } else {
                statusAccent
            },
            count = summary.unreadCount,
            borderColor = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Box(
                modifier = Modifier
                    .size(HermesTabLayout.avatarSize)
                    .clip(CircleShape)
                    .background(identity.container),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = identity.initials,
                    color = identity.accent,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = summary.agentName,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatInboxTime(summary.lastActivityAt),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)) {
                HermesStatusPill(
                    text = sessionSourceLabel(summary.source),
                    accent = MaterialTheme.colorScheme.primary
                )
                if (summary.pinned) {
                    HermesStatusPill(text = "Pinned", accent = MaterialTheme.colorScheme.primary)
                }
                if (summary.archived) {
                    HermesStatusPill(text = "Archived", accent = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                text = displayPreview,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        var menuOpen by rememberSaveable(summary.agentId, summary.sessionId) { mutableStateOf(false) }
        Box {
            AwwalTooltip(label = "Conversation actions") {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreHoriz, contentDescription = "Conversation actions")
                }
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(if (summary.pinned) "Unpin" else "Pin") },
                    onClick = {
                        onPin(!summary.pinned)
                        menuOpen = false
                    },
                    leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null) }
                )
                DropdownMenuItem(
                    text = { Text(if (summary.archived) "Unarchive" else "Archive") },
                    onClick = {
                        onArchive(!summary.archived)
                        menuOpen = false
                    },
                    leadingIcon = { Icon(Icons.Filled.Archive, contentDescription = null) }
                )
            }
        }
    }
    }
}

@Composable
private fun summarySegmentShape(index: Int, count: Int): androidx.compose.ui.graphics.Shape {
    val large = LocalHermesTokens.current.radius.xl
    val small = LocalHermesTokens.current.radius.xs
    return when {
        count <= 1 -> MaterialTheme.shapes.extraLarge
        index == 0 -> RoundedCornerShape(
            topStart = large,
            topEnd = large,
            bottomStart = small,
            bottomEnd = small
        )
        index == count - 1 -> RoundedCornerShape(
            topStart = small,
            topEnd = small,
            bottomStart = large,
            bottomEnd = large
        )
        else -> RoundedCornerShape(small)
    }
}
