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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import com.universal.messenger.ui.onboarding.AwwalAccountSetupDialog
import com.universal.messenger.viewmodel.AwwalSetupIntent
import com.universal.messenger.viewmodel.AwwalSetupState
import com.universal.messenger.ui.settings.SettingsScreen
import com.universal.messenger.ui.update.UpdateUiBindings
import com.universal.messenger.ui.theme.AwwalExpressiveFloatingDock
import com.universal.messenger.ui.theme.AwwalExpressiveFloatingDockDefaults
import com.universal.messenger.ui.theme.AwwalFloatingDockAction
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.HermesGroupCard
import com.universal.messenger.ui.theme.HermesInsetDivider
import com.universal.messenger.ui.theme.HermesPageHeader
import com.universal.messenger.ui.theme.HermesPrimaryAction
import com.universal.messenger.ui.theme.HermesRevealChip
import com.universal.messenger.ui.theme.HermesSectionLabel
import com.universal.messenger.ui.theme.HermesStatusPill
import com.universal.messenger.ui.theme.HermesTabLayout
import com.universal.messenger.ui.theme.HermesTabListPadding
import com.universal.messenger.ui.theme.HermesTertiaryAction
import com.universal.messenger.ui.theme.hermesOutlinedFieldColors
import com.universal.messenger.ui.theme.hermesTabScreen
import com.universal.messenger.ui.theme.agentVisualIdentityFor
import com.universal.messenger.ui.theme.QuietWarning
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.VaultPairingTokenUi
import java.text.DateFormat
import java.util.Date

enum class AwwalAppSection {
    Home,
    Agents,
    Vault,
    Settings,
    Chat
}

@Composable
fun AwwalAppShell(
    uiState: ChatUiState,
    accountSetupState: AwwalSetupState,
    googleSignInConfigured: Boolean,
    onAccountSetupIntent: (AwwalSetupIntent) -> Unit,
    onGoogleSignIn: () -> Unit,
    onCopyInstallationCommand: (String) -> Unit,
    currentSection: AwwalAppSection,
    onSectionChange: (AwwalAppSection) -> Unit,
    onNavigateBack: () -> Unit,
    onIntent: (ChatIntent) -> Unit,
    onUnlockVault: () -> Unit,
    onScanSetupQr: () -> Unit = {},
    onExportDiagnostics: () -> Unit = {},
    onShareConversation: (String) -> Unit = {},
    deliveryNotificationsEnabled: Boolean = true,
    onRequestDeliveryNotifications: () -> Unit = {},
    updateBindings: UpdateUiBindings = UpdateUiBindings(),
    consumePendingShare: Boolean = true,
    modifier: Modifier = Modifier
) {
    val topLevelSection = when (currentSection) {
        AwwalAppSection.Chat -> AwwalAppSection.Home
        AwwalAppSection.Vault -> AwwalAppSection.Settings
        else -> currentSection
    }
    val hapticView = LocalView.current
    fun navigate(section: AwwalAppSection) {
        if (section != currentSection) {
            hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        onSectionChange(section)
    }

    if (uiState.showOnboarding && !accountSetupState.showAdvancedRecovery) {
        AwwalAccountSetupDialog(
            state = accountSetupState,
            googleSignInConfigured = googleSignInConfigured,
            onIntent = onAccountSetupIntent,
            onGoogleSignIn = onGoogleSignIn,
            onCopyCommand = onCopyInstallationCommand,
            onDismiss = { onIntent(ChatIntent.DismissOnboarding) }
        )
    } else if (accountSetupState.showAdvancedRecovery) {
        OnboardingWizardDialog(
            uiState = uiState,
            onIntent = onIntent,
            onDismiss = {
                onAccountSetupIntent(AwwalSetupIntent.ShowAdvancedRecovery(false))
            },
            onScanSetupQr = onScanSetupQr
        )
    }

    val tokens = LocalHermesTokens.current
    val standardTabBottomPadding = tokens.spacing.lg
    val content: @Composable (bottomPadding: Dp) -> Unit = { bottomPadding ->
        when (currentSection) {
            AwwalAppSection.Home,
            AwwalAppSection.Chat -> HomeAdaptiveScaffold(
                uiState = uiState,
                currentSection = currentSection,
                onIntent = onIntent,
                onSectionChange = ::navigate,
                onNavigateBack = onNavigateBack,
                onShareConversation = onShareConversation,
                consumePendingShare = consumePendingShare,
                updateBindings = updateBindings,
                bottomPadding = bottomPadding
            )
            AwwalAppSection.Agents -> AgentsScreen(
                uiState = uiState,
                onIntent = onIntent,
                onOpenChat = { agentId ->
                    onIntent(ChatIntent.OpenChat(agentId))
                },
                bottomPadding = bottomPadding,
                includeStatusBarsPadding = true,
                modifier = Modifier.fillMaxSize()
            )
            AwwalAppSection.Vault -> VaultScreen(
                uiState = uiState,
                onUnlockVault = onUnlockVault,
                onGeneratePairingToken = { label, agentType, capabilities ->
                    onIntent(
                        ChatIntent.GeneratePairingToken(
                            label = label,
                            agentType = agentType,
                            capabilities = capabilities
                        )
                    )
                },
                onRevoke = { onIntent(ChatIntent.RevokePairingToken(it)) },
                onUpdate = { tokenId, label, agentType, capabilities ->
                    onIntent(ChatIntent.UpdatePairingToken(tokenId, label, agentType, capabilities))
                },
                onRegenerate = { onIntent(ChatIntent.RegeneratePairingToken(it)) },
                onLockVault = { onIntent(ChatIntent.LockVault) },
                onDismissGeneratedToken = { onIntent(ChatIntent.ClearGeneratedPairingToken) },
                onNavigateBack = onNavigateBack,
                bottomPadding = bottomPadding,
                includeStatusBarsPadding = true,
                modifier = Modifier.fillMaxSize()
            )
            AwwalAppSection.Settings -> SettingsScreen(
                uiState = uiState,
                onIntent = onIntent,
                onOpenVault = { navigate(AwwalAppSection.Vault) },
                onOpenOnboarding = {
                    hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onIntent(ChatIntent.ShowConnectionSettings)
                },
                onExportDiagnostics = onExportDiagnostics,
                deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                onRequestDeliveryNotifications = onRequestDeliveryNotifications,
                updateBindings = updateBindings,
                bottomPadding = bottomPadding,
                includeStatusBarsPadding = true,
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (!shouldShowNavigationSuite(currentSection)) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(tokens.surfaces.app)
        ) {
            content(standardTabBottomPadding)
        }
        return
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.surfaces.app)
    ) {
        if (maxWidth < 600.dp) {
            val compactContentBottomPadding =
                AwwalExpressiveFloatingDockDefaults.ContainerSize +
                    AwwalExpressiveFloatingDockDefaults.BottomOffset +
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() +
                    tokens.spacing.lg
            Box(modifier = Modifier.fillMaxSize()) {
                AwwalExpressiveFloatingDock(
                    actions = listOf(
                        AwwalFloatingDockAction(
                            icon = Icons.Filled.Home,
                            contentDescription = "Home",
                            selected = topLevelSection == AwwalAppSection.Home,
                            onClick = { navigate(AwwalAppSection.Home) }
                        ),
                        AwwalFloatingDockAction(
                            icon = Icons.Filled.People,
                            contentDescription = "Agents",
                            selected = topLevelSection == AwwalAppSection.Agents,
                            onClick = { navigate(AwwalAppSection.Agents) }
                        ),
                        AwwalFloatingDockAction(
                            icon = Icons.Filled.Settings,
                            contentDescription = "Settings",
                            selected = topLevelSection == AwwalAppSection.Settings,
                            onClick = { navigate(AwwalAppSection.Settings) }
                        )
                    ),
                    onPrimaryAction = {
                        hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onIntent(ChatIntent.ShowOnboarding)
                    },
                    primaryActionContentDescription = "Open setup",
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(1f)
                        .navigationBarsPadding()
                        .padding(bottom = AwwalExpressiveFloatingDockDefaults.BottomOffset)
                )
                content(compactContentBottomPadding)
            }
        } else {
            NavigationSuiteScaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = tokens.surfaces.app,
                navigationItems = {
                    NavigationSuiteItem(
                        selected = topLevelSection == AwwalAppSection.Home,
                        onClick = { navigate(AwwalAppSection.Home) },
                        icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                        label = { Text("Home") }
                    )
                    NavigationSuiteItem(
                        selected = topLevelSection == AwwalAppSection.Agents,
                        onClick = { navigate(AwwalAppSection.Agents) },
                        icon = { Icon(Icons.Filled.People, contentDescription = null) },
                        label = { Text("Agents") }
                    )
                    NavigationSuiteItem(
                        selected = topLevelSection == AwwalAppSection.Settings,
                        onClick = { navigate(AwwalAppSection.Settings) },
                        icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        label = { Text("Settings") }
                    )
                },
                primaryActionContent = {
                    FloatingActionButton(
                        onClick = {
                            hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onIntent(ChatIntent.ShowOnboarding)
                        }
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Open setup")
                    }
                }
            ) {
                content(standardTabBottomPadding)
            }
        }
    }
}

internal fun shouldShowNavigationSuite(section: AwwalAppSection): Boolean =
    section != AwwalAppSection.Chat

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun HomeAdaptiveScaffold(
    uiState: ChatUiState,
    onIntent: (ChatIntent) -> Unit,
    currentSection: AwwalAppSection,
    onSectionChange: (AwwalAppSection) -> Unit,
    onNavigateBack: () -> Unit,
    onShareConversation: (String) -> Unit,
    consumePendingShare: Boolean,
    updateBindings: UpdateUiBindings,
    bottomPadding: Dp = LocalHermesTokens.current.spacing.lg
) {
    val filteredSummaries = filterInboxSummaries(
        summaries = uiState.inboxSummaries,
        filter = uiState.inboxFilter,
        query = uiState.inboxSearchQuery
    )

    if (currentSection != AwwalAppSection.Chat) {
        HomeInboxScreen(
            summaries = filteredSummaries,
            inboxSearchQuery = uiState.inboxSearchQuery,
            inboxFilter = uiState.inboxFilter,
            onIntent = onIntent,
            onOpenChat = { agentId, sessionId ->
                onIntent(ChatIntent.OpenChat(agentId, sessionId))
            },
            hasConnectedAgents = uiState.availableAgents.isNotEmpty(),
            bottomPadding = bottomPadding,
            includeStatusBarsPadding = true,
            updateBindings = updateBindings,
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    val navigator = rememberListDetailPaneScaffoldNavigator<Any>()
    val detailDestination: Any = "${uiState.activeAgentId}:${uiState.activeSessionId}"

    LaunchedEffect(uiState.activeAgentId, uiState.activeSessionId) {
        navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, detailDestination)
    }

    ListDetailPaneScaffold(
        directive = navigator.scaffoldDirective,
        value = navigator.scaffoldValue,
        modifier = Modifier.fillMaxSize(),
        listPane = {
            AnimatedPane {
                HomeInboxScreen(
                    summaries = filteredSummaries,
                    inboxSearchQuery = uiState.inboxSearchQuery,
                    inboxFilter = uiState.inboxFilter,
                    onIntent = onIntent,
                    onOpenChat = { agentId, sessionId ->
                        onIntent(ChatIntent.OpenChat(agentId, sessionId))
                    },
                    hasConnectedAgents = uiState.availableAgents.isNotEmpty(),
                    bottomPadding = bottomPadding,
                    includeStatusBarsPadding = true,
                    updateBindings = updateBindings,
                    modifier = Modifier.fillMaxSize()
                )
            }
        },
        detailPane = {
            AnimatedPane {
                if (currentSection == AwwalAppSection.Chat) {
                    ChatIntegrationRoute(
                        uiState = uiState,
                        onIntent = onIntent,
                        onBackClick = onNavigateBack,
                        onShareConversation = onShareConversation,
                        consumePendingShare = consumePendingShare,
                        newRunsBlocked = updateBindings.state.blocksNewRuns,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    HomeChatPlaceholder()
                }
            }
        }
    )
}








@Composable
private fun HomeChatPlaceholder() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(LocalHermesTokens.current.spacing.lg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HermesPageHeader(
            title = "Select a chat",
            subtitle = "Pick a conversation from the inbox to open it here on larger screens."
        )
    }
}
