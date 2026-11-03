package com.universal.messenger.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.universal.messenger.prefs.AppearanceSettings
import com.universal.messenger.prefs.ThemeMode
import com.universal.messenger.ui.shell.AwwalAppSection
import com.universal.messenger.ui.shell.AwwalAppShell
import com.universal.messenger.ui.shell.AwwalNavigationSuite
import com.universal.messenger.ui.update.AwwalUpdateDetailsSheet
import com.universal.messenger.ui.update.UpdateUiBindings
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.AwwalSetupIntent
import com.universal.messenger.viewmodel.AwwalSetupState
import kotlinx.serialization.Serializable

@Serializable
internal data object HomeDestination

@Serializable
internal data object AgentsDestination

@Serializable
internal data object SettingsDestination

@Serializable
internal data object VaultDestination

/** T5-F5: Settings > Advanced > System status (full-screen, navigation suite visible). */
@Serializable
internal data object SystemStatusDestination

@Serializable
internal data class ChatDestination(
    val agentId: String,
    val sessionId: String? = null
)

internal fun NavDestination?.toAwwalSection(): AwwalAppSection = when {
    this == null -> AwwalAppSection.Home
    hasRoute<AgentsDestination>() -> AwwalAppSection.Agents
    hasRoute<SettingsDestination>() -> AwwalAppSection.Settings
    hasRoute<VaultDestination>() -> AwwalAppSection.Vault
    hasRoute<SystemStatusDestination>() -> AwwalAppSection.SystemStatus
    hasRoute<ChatDestination>() -> AwwalAppSection.Chat
    else -> AwwalAppSection.Home
}

internal fun NavHostController.navigateToTopLevel(section: AwwalAppSection) {
    val destination = when (section) {
        AwwalAppSection.Home -> HomeDestination
        AwwalAppSection.Agents -> AgentsDestination
        AwwalAppSection.Settings -> SettingsDestination
        AwwalAppSection.Vault,
        AwwalAppSection.SystemStatus,
        AwwalAppSection.Chat -> return
    }
    navigate(destination) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

internal fun NavHostController.navigateToChat(agentId: String, sessionId: String?) {
    val currentChatEntry = currentBackStackEntry
        ?.takeIf { it.destination.hasRoute<ChatDestination>() }
    navigate(ChatDestination(agentId, sessionId)) {
        if (currentChatEntry != null) {
            popUpTo(currentChatEntry.destination.id) {
                inclusive = true
            }
        }
        launchSingleTop = true
    }
}

@Composable
internal fun AwwalNavHost(
    uiState: ChatUiState,
    accountSetupState: AwwalSetupState,
    googleSignInConfigured: Boolean,
    onAccountSetupIntent: (AwwalSetupIntent) -> Unit,
    onGoogleSignIn: () -> Unit,
    onCopyInstallationCommand: (String) -> Unit,
    onIntent: (ChatIntent) -> Unit,
    onUnlockVault: () -> Unit,
    modifier: Modifier = Modifier,
    onScanSetupQr: () -> Unit = {},
    onExportDiagnostics: () -> Unit = {},
    onShareConversation: (String) -> Unit = {},
    deliveryNotificationsEnabled: Boolean = true,
    onRequestDeliveryNotifications: () -> Unit = {},
    updateBindings: UpdateUiBindings = UpdateUiBindings(),
    navController: NavHostController = rememberNavController(),
    appearance: AppearanceSettings = AppearanceSettings(),
    dynamicColorSupported: Boolean = false,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onDynamicColorChange: (Boolean) -> Unit = {}
) {
    fun navigate(section: AwwalAppSection) {
        when (section) {
            AwwalAppSection.Home,
            AwwalAppSection.Agents,
            AwwalAppSection.Settings -> navController.navigateToTopLevel(section)
            AwwalAppSection.Vault -> navController.navigate(VaultDestination) {
                launchSingleTop = true
            }
            AwwalAppSection.SystemStatus -> navController.navigate(SystemStatusDestination) {
                launchSingleTop = true
            }
            AwwalAppSection.Chat -> navController.navigateToChat(
                agentId = uiState.activeAgentId,
                sessionId = uiState.activeSessionId
            )
        }
    }

    val routedIntent: (ChatIntent) -> Unit = { intent ->
        when (intent) {
            is ChatIntent.OpenChat -> navController.navigateToChat(intent.agentId, intent.sessionId)
            is ChatIntent.SwitchAgent -> navController.navigateToChat(intent.agentId, sessionId = null)
            ChatIntent.OpenAgents -> navController.navigateToTopLevel(AwwalAppSection.Agents)
            else -> onIntent(intent)
        }
    }

    val currentEntry by navController.currentBackStackEntryAsState()
    val currentSection = currentEntry?.destination.toAwwalSection()

    AwwalNavigationSuite(
        currentSection = currentSection,
        onSectionChange = ::navigate,
        onPrimaryAction = { onIntent(ChatIntent.ShowOnboarding) },
        modifier = modifier
    ) { contentBottomPadding ->
        NavHost(
            navController = navController,
            startDestination = HomeDestination
        ) {
            composable<HomeDestination> {
                AwwalAppShell(
                    uiState = uiState,
                    accountSetupState = accountSetupState,
                    googleSignInConfigured = googleSignInConfigured,
                    onAccountSetupIntent = onAccountSetupIntent,
                    onGoogleSignIn = onGoogleSignIn,
                    onCopyInstallationCommand = onCopyInstallationCommand,
                    currentSection = AwwalAppSection.Home,
                    onSectionChange = ::navigate,
                    onNavigateBack = navController::navigateUp,
                    onIntent = routedIntent,
                    onUnlockVault = onUnlockVault,
                    onScanSetupQr = onScanSetupQr,
                    onExportDiagnostics = onExportDiagnostics,
                    onShareConversation = onShareConversation,
                    deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                    onRequestDeliveryNotifications = onRequestDeliveryNotifications,
                    updateBindings = updateBindings,
                    contentBottomPadding = contentBottomPadding,
                    appearance = appearance,
                    dynamicColorSupported = dynamicColorSupported,
                    onThemeModeChange = onThemeModeChange,
                    onDynamicColorChange = onDynamicColorChange
                )
            }
            composable<AgentsDestination> {
                AwwalAppShell(
                    uiState = uiState,
                    accountSetupState = accountSetupState,
                    googleSignInConfigured = googleSignInConfigured,
                    onAccountSetupIntent = onAccountSetupIntent,
                    onGoogleSignIn = onGoogleSignIn,
                    onCopyInstallationCommand = onCopyInstallationCommand,
                    currentSection = AwwalAppSection.Agents,
                    onSectionChange = ::navigate,
                    onNavigateBack = navController::navigateUp,
                    onIntent = routedIntent,
                    onUnlockVault = onUnlockVault,
                    onScanSetupQr = onScanSetupQr,
                    onExportDiagnostics = onExportDiagnostics,
                    onShareConversation = onShareConversation,
                    deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                    onRequestDeliveryNotifications = onRequestDeliveryNotifications,
                    updateBindings = updateBindings,
                    contentBottomPadding = contentBottomPadding,
                    appearance = appearance,
                    dynamicColorSupported = dynamicColorSupported,
                    onThemeModeChange = onThemeModeChange,
                    onDynamicColorChange = onDynamicColorChange
                )
            }
            composable<SettingsDestination> {
                AwwalAppShell(
                    uiState = uiState,
                    accountSetupState = accountSetupState,
                    googleSignInConfigured = googleSignInConfigured,
                    onAccountSetupIntent = onAccountSetupIntent,
                    onGoogleSignIn = onGoogleSignIn,
                    onCopyInstallationCommand = onCopyInstallationCommand,
                    currentSection = AwwalAppSection.Settings,
                    onSectionChange = ::navigate,
                    onNavigateBack = navController::navigateUp,
                    onIntent = routedIntent,
                    onUnlockVault = onUnlockVault,
                    onScanSetupQr = onScanSetupQr,
                    onExportDiagnostics = onExportDiagnostics,
                    onShareConversation = onShareConversation,
                    deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                    onRequestDeliveryNotifications = onRequestDeliveryNotifications,
                    updateBindings = updateBindings,
                    contentBottomPadding = contentBottomPadding,
                    appearance = appearance,
                    dynamicColorSupported = dynamicColorSupported,
                    onThemeModeChange = onThemeModeChange,
                    onDynamicColorChange = onDynamicColorChange
                )
            }
            composable<VaultDestination> {
                AwwalAppShell(
                    uiState = uiState,
                    accountSetupState = accountSetupState,
                    googleSignInConfigured = googleSignInConfigured,
                    onAccountSetupIntent = onAccountSetupIntent,
                    onGoogleSignIn = onGoogleSignIn,
                    onCopyInstallationCommand = onCopyInstallationCommand,
                    currentSection = AwwalAppSection.Vault,
                    onSectionChange = ::navigate,
                    onNavigateBack = navController::navigateUp,
                    onIntent = routedIntent,
                    onUnlockVault = onUnlockVault,
                    onScanSetupQr = onScanSetupQr,
                    onExportDiagnostics = onExportDiagnostics,
                    onShareConversation = onShareConversation,
                    deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                    onRequestDeliveryNotifications = onRequestDeliveryNotifications,
                    updateBindings = updateBindings,
                    contentBottomPadding = contentBottomPadding,
                    appearance = appearance,
                    dynamicColorSupported = dynamicColorSupported,
                    onThemeModeChange = onThemeModeChange,
                    onDynamicColorChange = onDynamicColorChange
                )
            }
            composable<SystemStatusDestination> {
                AwwalAppShell(
                    uiState = uiState,
                    accountSetupState = accountSetupState,
                    googleSignInConfigured = googleSignInConfigured,
                    onAccountSetupIntent = onAccountSetupIntent,
                    onGoogleSignIn = onGoogleSignIn,
                    onCopyInstallationCommand = onCopyInstallationCommand,
                    currentSection = AwwalAppSection.SystemStatus,
                    onSectionChange = ::navigate,
                    onNavigateBack = navController::navigateUp,
                    onIntent = routedIntent,
                    onUnlockVault = onUnlockVault,
                    onScanSetupQr = onScanSetupQr,
                    onExportDiagnostics = onExportDiagnostics,
                    onShareConversation = onShareConversation,
                    deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                    onRequestDeliveryNotifications = onRequestDeliveryNotifications,
                    updateBindings = updateBindings,
                    contentBottomPadding = contentBottomPadding,
                    appearance = appearance,
                    dynamicColorSupported = dynamicColorSupported,
                    onThemeModeChange = onThemeModeChange,
                    onDynamicColorChange = onDynamicColorChange
                )
            }
            composable<ChatDestination> { backStackEntry ->
                val destination = backStackEntry.toRoute<ChatDestination>()
                var destinationApplied by remember(backStackEntry.id) { mutableStateOf(false) }
                LaunchedEffect(destination) {
                    onIntent(
                        ChatIntent.OpenChat(
                            agentId = destination.agentId,
                            sessionId = destination.sessionId
                        )
                    )
                }
                LaunchedEffect(
                    destination,
                    uiState.activeAgentId,
                    uiState.activeSessionId,
                    destinationApplied
                ) {
                    val destinationMatchesState =
                        uiState.activeAgentId == destination.agentId &&
                            (destination.sessionId == null || uiState.activeSessionId == destination.sessionId)
                    if (!destinationApplied && destinationMatchesState) {
                        destinationApplied = true
                    } else if (
                        destinationApplied &&
                        (uiState.activeAgentId != destination.agentId ||
                            uiState.activeSessionId != destination.sessionId)
                    ) {
                        navController.navigateToChat(
                            agentId = uiState.activeAgentId,
                            sessionId = uiState.activeSessionId
                        )
                    }
                }
                AwwalAppShell(
                    uiState = uiState,
                    accountSetupState = accountSetupState,
                    googleSignInConfigured = googleSignInConfigured,
                    onAccountSetupIntent = onAccountSetupIntent,
                    onGoogleSignIn = onGoogleSignIn,
                    onCopyInstallationCommand = onCopyInstallationCommand,
                    currentSection = AwwalAppSection.Chat,
                    onSectionChange = ::navigate,
                    onNavigateBack = navController::navigateUp,
                    onIntent = routedIntent,
                    onUnlockVault = onUnlockVault,
                    onScanSetupQr = onScanSetupQr,
                    onExportDiagnostics = onExportDiagnostics,
                    onShareConversation = onShareConversation,
                    deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                    onRequestDeliveryNotifications = onRequestDeliveryNotifications,
                    updateBindings = updateBindings,
                    consumePendingShare = destinationApplied &&
                        destination.agentId == "hermes" &&
                        destination.agentId == uiState.activeAgentId &&
                        destination.sessionId != null &&
                        destination.sessionId == uiState.activeSessionId,
                    contentBottomPadding = contentBottomPadding,
                    appearance = appearance,
                    dynamicColorSupported = dynamicColorSupported,
                    onThemeModeChange = onThemeModeChange,
                    onDynamicColorChange = onDynamicColorChange
                )
            }
        }
    }

    AwwalUpdateDetailsSheet(updateBindings)

    LaunchedEffect(
        uiState.pendingShareText,
        uiState.pendingShareAttachment?.id
    ) {
        if (uiState.pendingShareText != null || uiState.pendingShareAttachment != null) {
            navController.navigateToChat(agentId = "hermes", sessionId = null)
        }
    }
}
