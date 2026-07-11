package com.universal.messenger.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.universal.messenger.ui.shell.HermesAppSection
import com.universal.messenger.ui.shell.HermesAppShell
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatUiState
import kotlinx.serialization.Serializable

@Serializable
internal data object HomeDestination

@Serializable
internal data object AgentsDestination

@Serializable
internal data object SettingsDestination

@Serializable
internal data object VaultDestination

@Serializable
internal data class ChatDestination(
    val agentId: String,
    val sessionId: String? = null
)

internal fun NavHostController.navigateToTopLevel(section: HermesAppSection) {
    val destination = when (section) {
        HermesAppSection.Home -> HomeDestination
        HermesAppSection.Agents -> AgentsDestination
        HermesAppSection.Settings -> SettingsDestination
        HermesAppSection.Vault,
        HermesAppSection.Chat -> return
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
    onIntent: (ChatIntent) -> Unit,
    onUnlockVault: () -> Unit,
    onScanSetupQr: () -> Unit = {},
    onExportDiagnostics: () -> Unit = {},
    onShareConversation: (String) -> Unit = {},
    deliveryNotificationsEnabled: Boolean = true,
    onRequestDeliveryNotifications: () -> Unit = {},
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    fun navigate(section: HermesAppSection) {
        when (section) {
            HermesAppSection.Home,
            HermesAppSection.Agents,
            HermesAppSection.Settings -> navController.navigateToTopLevel(section)
            HermesAppSection.Vault -> navController.navigate(VaultDestination) {
                launchSingleTop = true
            }
            HermesAppSection.Chat -> navController.navigateToChat(
                agentId = uiState.activeAgentId,
                sessionId = uiState.activeSessionId
            )
        }
    }

    val routedIntent: (ChatIntent) -> Unit = { intent ->
        when (intent) {
            is ChatIntent.OpenChat -> navController.navigateToChat(intent.agentId, intent.sessionId)
            is ChatIntent.SwitchAgent -> navController.navigateToChat(intent.agentId, sessionId = null)
            ChatIntent.OpenAgents -> navController.navigateToTopLevel(HermesAppSection.Agents)
            else -> onIntent(intent)
        }
    }

    NavHost(
        navController = navController,
        startDestination = HomeDestination,
        modifier = modifier
    ) {
        composable<HomeDestination> {
            HermesAppShell(
                uiState = uiState,
                currentSection = HermesAppSection.Home,
                onSectionChange = ::navigate,
                onNavigateBack = navController::navigateUp,
                onIntent = routedIntent,
                onUnlockVault = onUnlockVault,
                onScanSetupQr = onScanSetupQr,
                onExportDiagnostics = onExportDiagnostics,
                onShareConversation = onShareConversation,
                deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                onRequestDeliveryNotifications = onRequestDeliveryNotifications
            )
        }
        composable<AgentsDestination> {
            HermesAppShell(
                uiState = uiState,
                currentSection = HermesAppSection.Agents,
                onSectionChange = ::navigate,
                onNavigateBack = navController::navigateUp,
                onIntent = routedIntent,
                onUnlockVault = onUnlockVault,
                onScanSetupQr = onScanSetupQr,
                onExportDiagnostics = onExportDiagnostics,
                onShareConversation = onShareConversation,
                deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                onRequestDeliveryNotifications = onRequestDeliveryNotifications
            )
        }
        composable<SettingsDestination> {
            HermesAppShell(
                uiState = uiState,
                currentSection = HermesAppSection.Settings,
                onSectionChange = ::navigate,
                onNavigateBack = navController::navigateUp,
                onIntent = routedIntent,
                onUnlockVault = onUnlockVault,
                onScanSetupQr = onScanSetupQr,
                onExportDiagnostics = onExportDiagnostics,
                onShareConversation = onShareConversation,
                deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                onRequestDeliveryNotifications = onRequestDeliveryNotifications
            )
        }
        composable<VaultDestination> {
            HermesAppShell(
                uiState = uiState,
                currentSection = HermesAppSection.Vault,
                onSectionChange = ::navigate,
                onNavigateBack = navController::navigateUp,
                onIntent = routedIntent,
                onUnlockVault = onUnlockVault,
                onScanSetupQr = onScanSetupQr,
                onExportDiagnostics = onExportDiagnostics,
                onShareConversation = onShareConversation,
                deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                onRequestDeliveryNotifications = onRequestDeliveryNotifications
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
            HermesAppShell(
                uiState = uiState,
                currentSection = HermesAppSection.Chat,
                onSectionChange = ::navigate,
                onNavigateBack = navController::navigateUp,
                onIntent = routedIntent,
                onUnlockVault = onUnlockVault,
                onScanSetupQr = onScanSetupQr,
                onExportDiagnostics = onExportDiagnostics,
                onShareConversation = onShareConversation,
                deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                onRequestDeliveryNotifications = onRequestDeliveryNotifications,
                consumePendingShare = destinationApplied &&
                    destination.agentId == "hermes" &&
                    destination.agentId == uiState.activeAgentId &&
                    destination.sessionId != null &&
                    destination.sessionId == uiState.activeSessionId
            )
        }
    }

    LaunchedEffect(
        uiState.pendingShareText,
        uiState.pendingShareAttachment?.id
    ) {
        if (uiState.pendingShareText != null || uiState.pendingShareAttachment != null) {
            navController.navigateToChat(agentId = "hermes", sessionId = null)
        }
    }
}
