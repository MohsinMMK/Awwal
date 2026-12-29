package com.universal.messenger.ui.shell

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldValue
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import com.universal.messenger.ui.theme.AwwalTooltip
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.filterInboxSummaries
import com.universal.messenger.prefs.AppearanceSettings
import com.universal.messenger.prefs.ThemeMode
import androidx.lifecycle.compose.LifecycleStartEffect
import com.universal.messenger.ui.chat.ChatIntegrationRoute
import com.universal.messenger.ui.states.ConnectionStatusBanner
import com.universal.messenger.ui.onboarding.AwwalAccountSetupDialog
import com.universal.messenger.ui.onboarding.OnboardingWizardDialog
import com.universal.messenger.ui.settings.SettingsScreen
import com.universal.messenger.ui.settings.SystemStatusScreen
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.ui.update.UpdateUiBindings
import com.universal.messenger.viewmodel.AwwalSetupIntent
import com.universal.messenger.viewmodel.AwwalSetupState
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState

enum class AwwalAppSection {
    Home,
    Agents,
    Vault,
    Settings,
    /** T5-F5: Settings > Advanced > System status. */
    SystemStatus,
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
    modifier: Modifier = Modifier,
    onScanSetupQr: () -> Unit = {},
    onExportDiagnostics: () -> Unit = {},
    onShareConversation: (String) -> Unit = {},
    deliveryNotificationsEnabled: Boolean = true,
    onRequestDeliveryNotifications: () -> Unit = {},
    updateBindings: UpdateUiBindings = UpdateUiBindings(),
    consumePendingShare: Boolean = true,
    composerReady: Boolean = true,
    contentBottomPadding: Dp = LocalAwwalTokens.current.spacing.lg,
    appearance: AppearanceSettings = AppearanceSettings(),
    dynamicColorSupported: Boolean = false,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onDynamicColorChange: (Boolean) -> Unit = {},
    systemSurfaces: SystemSurfaceBindings = SystemSurfaceBindings()
) {
    val hapticView = LocalView.current
    // T6-F3: re-probe the gateway on app start / return to foreground (no periodic polling).
    LifecycleStartEffect(Unit) {
        onIntent(ChatIntent.RefreshGatewayConnectionStatus)
        onStopOrDispose { }
    }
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

    val bottomPadding = contentBottomPadding
    Box(modifier = modifier.fillMaxSize()) {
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
                composerReady = composerReady,
                updateBindings = updateBindings,
                bottomPadding = bottomPadding,
                systemSurfaces = systemSurfaces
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
                modifier = Modifier.fillMaxSize(),
                appearance = appearance,
                dynamicColorSupported = dynamicColorSupported,
                onThemeModeChange = onThemeModeChange,
                onDynamicColorChange = onDynamicColorChange,
                onOpenSystemStatus = { navigate(AwwalAppSection.SystemStatus) },
                showWidgetPreviews = systemSurfaces.showWidgetPreviews,
                onShowWidgetPreviewsChange = systemSurfaces.onShowWidgetPreviewsChange
            )
            AwwalAppSection.SystemStatus -> SystemStatusScreen(
                state = uiState.systemStatus,
                gatewayConfigured = uiState.gatewayBaseUrl.isNotBlank() ||
                    uiState.defaultGatewayBaseUrl.isNotBlank(),
                onRefresh = { onIntent(ChatIntent.RefreshSystemStatus) },
                onNavigateBack = onNavigateBack,
                onReconnect = { onIntent(ChatIntent.ShowConnectionSettings) },
                onOpenSetup = { onIntent(ChatIntent.ShowOnboarding) },
                bottomPadding = bottomPadding,
                includeStatusBarsPadding = true,
                // The revision changes on every credential install (also a same-URL re-pair after
                // Reconnect), which resets the status; the URL alone would leave it unloaded.
                gatewayKey = "${uiState.gatewayBaseUrl}#${uiState.systemStatus.gatewayRevision}",
                modifier = Modifier.fillMaxSize()
            )
        }
    }

}

/**
 * App-wide adaptive navigation: Material 3 [NavigationSuiteScaffold] picks the short navigation bar
 * on compact windows and the navigation rail on wider ones. It wraps the app `NavHost` once so the
 * navigation component is not recreated per destination, and hides itself (animated) in Chat.
 */
@Composable
internal fun AwwalNavigationSuite(
    currentSection: AwwalAppSection,
    onSectionChange: (AwwalAppSection) -> Unit,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (contentBottomPadding: Dp) -> Unit
) {
    val topLevelSection = topLevelSectionFor(currentSection)
    val hapticView = LocalView.current
    fun navigate(section: AwwalAppSection) {
        if (section != topLevelSection) {
            hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
        onSectionChange(section)
    }

    val showNavigationSuite = shouldShowNavigationSuite(currentSection)
    val navigationSuiteState = rememberNavigationSuiteScaffoldState(
        initialValue = if (showNavigationSuite) {
            NavigationSuiteScaffoldValue.Visible
        } else {
            NavigationSuiteScaffoldValue.Hidden
        }
    )
    LaunchedEffect(showNavigationSuite) {
        if (showNavigationSuite) navigationSuiteState.show() else navigationSuiteState.hide()
    }
    val navigationSuiteType = NavigationSuiteScaffoldDefaults.navigationSuiteType(
        currentWindowAdaptiveInfoV2()
    )
    // On bar layouts the scaffold places the primary action above the bar, over the content's
    // bottom edge; reserve that space so the last list row stays reachable.
    val standardBottomPadding = LocalAwwalTokens.current.spacing.lg
    val contentBottomPadding = if (showNavigationSuite && navigationSuiteType.isBarLayout()) {
        standardBottomPadding + PrimaryActionClearance
    } else {
        standardBottomPadding
    }

    NavigationSuiteScaffold(
        modifier = modifier.fillMaxSize(),
        navigationSuiteType = navigationSuiteType,
        state = navigationSuiteState,
        navigationItems = {
            AwwalNavigationItem(
                navigationSuiteType = navigationSuiteType,
                label = "Home",
                icon = AwwalIcons.Home,
                selectedIcon = AwwalIcons.HomeFilled,
                selected = topLevelSection == AwwalAppSection.Home,
                onClick = { navigate(AwwalAppSection.Home) }
            )
            AwwalNavigationItem(
                navigationSuiteType = navigationSuiteType,
                label = "Agents",
                icon = AwwalIcons.People,
                selectedIcon = AwwalIcons.PeopleFilled,
                selected = topLevelSection == AwwalAppSection.Agents,
                onClick = { navigate(AwwalAppSection.Agents) }
            )
            AwwalNavigationItem(
                navigationSuiteType = navigationSuiteType,
                label = "Settings",
                icon = AwwalIcons.Settings,
                selectedIcon = AwwalIcons.SettingsFilled,
                selected = topLevelSection == AwwalAppSection.Settings,
                onClick = { navigate(AwwalAppSection.Settings) }
            )
        },
        primaryActionContent = {
            if (showNavigationSuite) {
                AwwalTooltip(label = "Open setup") {
                    FloatingActionButton(
                        // The scaffold aligns the FAB to the window edge but does not inset it:
                        // in landscape the 3-button navigation bar (or a cutout) sits on that edge.
                        modifier = Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                        ),
                        onClick = {
                            hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onPrimaryAction()
                        }
                    ) {
                        Icon(AwwalIcons.Add, contentDescription = "Open setup")
                    }
                }
            }
        }
    ) {
        content(contentBottomPadding)
    }
}

/** Space a standard FAB (56dp) plus its 16dp scaffold margin occupies above a navigation bar. */
private val PrimaryActionClearance = 72.dp

private fun NavigationSuiteType.isBarLayout(): Boolean =
    this == NavigationSuiteType.ShortNavigationBarCompact ||
        this == NavigationSuiteType.ShortNavigationBarMedium ||
        this == NavigationSuiteType.NavigationBar

@Composable
private fun AwwalNavigationItem(
    navigationSuiteType: NavigationSuiteType,
    label: String,
    icon: ImageVector,
    selectedIcon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    NavigationSuiteItem(
        selected = selected,
        onClick = onClick,
        icon = {
            Icon(
                imageVector = if (selected) selectedIcon else icon,
                contentDescription = null
            )
        },
        label = { Text(label) },
        navigationSuiteType = navigationSuiteType
    )
}

internal fun topLevelSectionFor(section: AwwalAppSection): AwwalAppSection = when (section) {
    AwwalAppSection.Chat -> AwwalAppSection.Home
    AwwalAppSection.Vault -> AwwalAppSection.Settings
    AwwalAppSection.SystemStatus -> AwwalAppSection.Settings
    else -> section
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
    composerReady: Boolean,
    updateBindings: UpdateUiBindings,
    bottomPadding: Dp = LocalAwwalTokens.current.spacing.lg,
    systemSurfaces: SystemSurfaceBindings = SystemSurfaceBindings()
) {
    val filteredSummaries = remember(uiState.inboxSummaries, uiState.inboxFilter, uiState.inboxSearchQuery) {
        filterInboxSummaries(
            summaries = uiState.inboxSummaries,
            filter = uiState.inboxFilter,
            query = uiState.inboxSearchQuery
        )
    }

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
            modifier = Modifier.fillMaxSize(),
            connectionBanner = { HomeConnectionBanner(uiState, onIntent) },
            isRefreshing = uiState.inboxRefresh.refreshing,
            refreshErrorSerial = uiState.inboxRefresh.errorSerial,
            refreshError = uiState.inboxRefresh.error,
            onRefresh = { onIntent(ChatIntent.RefreshInbox) },
            agentAliases = uiState.agentAliases,
            canPinShortcuts = systemSurfaces.canPinShortcuts,
            onPinConversationShortcut = systemSurfaces.onPinConversationShortcut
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
                    modifier = Modifier.fillMaxSize(),
                    connectionBanner = { HomeConnectionBanner(uiState, onIntent) },
                    isRefreshing = uiState.inboxRefresh.refreshing,
                    refreshErrorSerial = uiState.inboxRefresh.errorSerial,
                    refreshError = uiState.inboxRefresh.error,
                    onRefresh = { onIntent(ChatIntent.RefreshInbox) },
                    agentAliases = uiState.agentAliases,
                    canPinShortcuts = systemSurfaces.canPinShortcuts,
                    onPinConversationShortcut = systemSurfaces.onPinConversationShortcut
                )
            }
        },
        detailPane = {
            AnimatedPane {
                // Only reached for the Chat route: other sections return early above.
                ChatIntegrationRoute(
                    uiState = uiState,
                    onIntent = onIntent,
                    onBackClick = onNavigateBack,
                    onShareConversation = onShareConversation,
                    consumePendingShare = consumePendingShare,
                    composerReady = composerReady,
                    newRunsBlocked = updateBindings.state.blocksNewRuns,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    )
}

@Composable
private fun HomeConnectionBanner(uiState: ChatUiState, onIntent: (ChatIntent) -> Unit) {
    ConnectionStatusBanner(
        state = uiState.connectionBanner,
        onRetry = { onIntent(ChatIntent.RefreshGatewayConnectionStatus) },
        onReconnect = { onIntent(ChatIntent.ShowConnectionSettings) },
        modifier = Modifier.padding(vertical = LocalAwwalTokens.current.spacing.xs)
    )
}
