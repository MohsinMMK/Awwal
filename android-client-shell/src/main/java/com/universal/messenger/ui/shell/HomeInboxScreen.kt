package com.universal.messenger.ui.shell

import android.content.ClipData
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons

import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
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
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.BuildConfig
import com.universal.messenger.db.AgentEntity
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.model.InboxFilter
import com.universal.messenger.model.filterInboxSummaries
import com.universal.messenger.ui.theme.AdaptiveContentWidth
import com.universal.messenger.ui.agents.AgentProfileSelector
import com.universal.messenger.ui.agents.toAgentPickerModel
import com.universal.messenger.ui.chat.ChatIntegrationRoute
import com.universal.messenger.ui.onboarding.OnboardingWizardDialog
import com.universal.messenger.ui.settings.SettingsScreen
import com.universal.messenger.ui.theme.AwwalConnectedFilterChip
import com.universal.messenger.ui.theme.AwwalSearchField
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.HermesGroupCard
import com.universal.messenger.ui.theme.HermesInsetDivider
import com.universal.messenger.ui.theme.HermesRevealChip
import com.universal.messenger.ui.theme.HermesSectionLabel
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.HermesTabLayout
import com.universal.messenger.ui.theme.HermesTabListPadding
import com.universal.messenger.ui.theme.HermesTertiaryAction
import com.universal.messenger.ui.theme.hermesTabScreen
import com.universal.messenger.ui.theme.agentVisualIdentityFor
import com.universal.messenger.ui.theme.QuietWarning
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.VaultPairingTokenUi
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

@Composable
internal fun HomeInboxScreen(
    summaries: List<AgentInboxSummary>,
    inboxSearchQuery: String,
    inboxFilter: InboxFilter,
    onIntent: (ChatIntent) -> Unit,
    onOpenChat: (agentId: String, sessionId: String) -> Unit,
    onConnectAgent: () -> Unit,
    onChooseAgent: () -> Unit,
    hasConnectedAgents: Boolean,
    bottomPadding: Dp,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier
) {
    var searchVisible by rememberSaveable { mutableStateOf(inboxSearchQuery.isNotBlank()) }
    val tokens = LocalHermesTokens.current
    val isFiltered = inboxSearchQuery.isNotBlank() || inboxFilter != InboxFilter.All
    val showEmptyAction = summaries.isEmpty() && !isFiltered

    Box(modifier = modifier.fillMaxSize()) {
        AdaptiveContentWidth(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .hermesTabScreen(includeStatusBarsPadding, bottomPadding),
                contentPadding = HermesTabListPadding,
                verticalArrangement = Arrangement.spacedBy(HermesTabLayout.sectionSpacing)
            ) {
                item {
                    HomeTopBar(
                        onSearchClick = { searchVisible = !searchVisible },
                        onMoreClick = onConnectAgent
                    )
                }

                if (searchVisible) {
                    item {
                        AwwalSearchField(
                            value = inboxSearchQuery,
                            onValueChange = { onIntent(ChatIntent.SetInboxSearchQuery(it)) },
                            label = { Text("Search chats") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(tokens.spacing.xs)) {
                            items(InboxFilter.entries) { filter ->
                                AwwalConnectedFilterChip(
                                    selected = inboxFilter == filter,
                                    onClick = { onIntent(ChatIntent.SetInboxFilter(filter)) },
                                    label = { Text(filter.name) }
                                )
                            }
                        }
                    }
                } else if (isFiltered) {
                    item {
                        LaunchedEffect(Unit) {
                            onIntent(ChatIntent.SetInboxSearchQuery(""))
                            onIntent(ChatIntent.SetInboxFilter(InboxFilter.All))
                        }
                    }
                }

                if (summaries.isEmpty()) {
                    item {
                        HomeEmptyInboxCanvas(
                            inboxSearchQuery = inboxSearchQuery,
                            inboxFilter = inboxFilter,
                            hasConnectedAgents = hasConnectedAgents
                        )
                    }
                } else {
                    item { HermesSectionLabel(text = "Chats") }
                    item {
                        HermesGroupCard {
                            Column(modifier = Modifier.padding(vertical = tokens.spacing.xs)) {
                                summaries.forEachIndexed { index, summary ->
                                    SummaryRow(
                                        summary = summary,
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
                                    if (index < summaries.lastIndex) {
                                        HermesInsetDivider()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showEmptyAction) {
            SmallFloatingActionButton(
                onClick = if (hasConnectedAgents) onChooseAgent else onConnectAgent,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = HermesTabLayout.horizontalPadding + tokens.spacing.sm,
                        bottom = bottomPadding + tokens.spacing.xl
                    ),
                containerColor = MaterialTheme.colorScheme.onBackground,
                contentColor = MaterialTheme.colorScheme.background
            ) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = if (hasConnectedAgents) "Choose agent" else "Connect agent"
                )
            }
        }
    }
}

@Composable
private fun HomeTopBar(
    onSearchClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val tokens = LocalHermesTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = tokens.spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Awwal",
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onSearchClick) {
            Icon(Icons.Filled.Search, contentDescription = "Search chats")
        }
        IconButton(onClick = onMoreClick) {
            Icon(Icons.Filled.MoreHoriz, contentDescription = "Open setup")
        }
    }
}

@Composable
private fun HomeEmptyInboxCanvas(
    inboxSearchQuery: String,
    inboxFilter: InboxFilter,
    hasConnectedAgents: Boolean
) {
    val tokens = LocalHermesTokens.current
    val isFiltered = inboxSearchQuery.isNotBlank() || inboxFilter != InboxFilter.All
    val eyebrow = if (isFiltered) "No matches" else "No chats yet"
    val title = when {
        isFiltered -> "Nothing found"
        hasConnectedAgents -> "Create your first chat"
        else -> "Connect your first agent"
    }
    val message = when {
        isFiltered -> "Try a different search or switch back to All."
        hasConnectedAgents -> "Pick an agent and start a focused thread from one gateway."
        else -> "Set up the gateway once, then add Hermes from the app."
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 430.dp)
            .padding(top = tokens.spacing.xl)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = tokens.spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            Surface(
                modifier = Modifier.size(88.dp),
                shape = CircleShape,
                color = tokens.containers.highest,
                border = BorderStroke(1.dp, tokens.controls.border)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (hasConnectedAgents) Icons.Filled.People else Icons.Filled.VpnKey,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Text(
                text = eyebrow,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth(0.72f),
                maxLines = 3,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
internal fun SummaryRow(
    summary: AgentInboxSummary,
    onOpenChat: (agentId: String, sessionId: String) -> Unit,
    onPin: (Boolean) -> Unit,
    onArchive: (Boolean) -> Unit
) {
    val identity = agentVisualIdentityFor(summary.agentId, summary.agentName)
    val statusAccent = MaterialTheme.colorScheme.tertiary
    val previewText = summary.previewText.ifBlank { "Ready to chat" }
    val displayPreview = when {
        previewText.equals(summary.agentDescription, ignoreCase = true) ->
            "Ready to resume this conversation."
        else -> previewText
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenChat(summary.agentId, summary.sessionId) }
            .padding(
                horizontal = LocalHermesTokens.current.spacing.md,
                vertical = LocalHermesTokens.current.spacing.sm
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
    ) {
        Box(
            modifier = Modifier.size(HermesTabLayout.avatarSize + 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(HermesTabLayout.avatarSize)
                    .align(Alignment.Center)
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
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .align(Alignment.TopEnd)
                    .background(MaterialTheme.colorScheme.background, CircleShape)
                    .padding(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(statusAccent)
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
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.MoreHoriz, contentDescription = "Conversation actions")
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
