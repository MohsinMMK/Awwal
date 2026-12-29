package com.universal.messenger.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import com.universal.messenger.R
import com.universal.messenger.conversations.ConversationKey
import com.universal.messenger.conversations.ConversationLaunchRequest
import com.universal.messenger.conversations.ConversationLaunchValidation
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
import com.universal.messenger.ui.shell.SystemSurfaceBindings
import com.universal.messenger.db.AgentInboxSummary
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
    onDynamicColorChange: (Boolean) -> Unit = {},
    /** T4: a notification / shortcut / widget launch to route once (see [routeConversationLaunch]). */
    pendingLaunch: ConversationLaunchRequest? = null,
    onLaunchConsumed: () -> Unit = {},
    /** T4: the applied Chat conversation on screen, or (null, null). */
    onVisibleConversationChanged: (agentId: String?, sessionId: String?) -> Unit = { _, _ -> },
    /** T4: checks a launch against the active gateway and Room before navigating. */
    launchValidator: suspend (ConversationKey) -> ConversationLaunchValidation = { ConversationLaunchValidation.VALID },
    /** T4-F2: Home row menu "Add to Home screen". */
    canPinShortcuts: Boolean = false,
    onPinConversationShortcut: (AgentInboxSummary) -> Unit = {},
    /** T4-F3: widget message previews setting. */
    showWidgetPreviews: Boolean = true,
    onShowWidgetPreviewsChange: (Boolean) -> Unit = {}
) {
    val systemSurfaces = SystemSurfaceBindings(
        canPinShortcuts = canPinShortcuts,
        onPinConversationShortcut = onPinConversationShortcut,
        showWidgetPreviews = showWidgetPreviews,
        onShowWidgetPreviewsChange = onShowWidgetPreviewsChange
    )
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

    // T4: which applied Chat entry is on screen. Keyed by back stack entry id so a replaced Chat's
    // late dispose never clears its successor.
    var visibleChat by remember { mutableStateOf<VisibleChat?>(null) }
    LaunchedEffect(currentSection) {
        if (currentSection != AwwalAppSection.Chat) visibleChat = null
    }
    val latestOnVisibleConversationChanged by rememberUpdatedState(onVisibleConversationChanged)
    LaunchedEffect(visibleChat) {
        latestOnVisibleConversationChanged(visibleChat?.agentId, visibleChat?.sessionId)
    }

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
                    onDynamicColorChange = onDynamicColorChange,
                    systemSurfaces = systemSurfaces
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
                    onDynamicColorChange = onDynamicColorChange,
                    systemSurfaces = systemSurfaces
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
                    onDynamicColorChange = onDynamicColorChange,
                    systemSurfaces = systemSurfaces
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
                    onDynamicColorChange = onDynamicColorChange,
                    systemSurfaces = systemSurfaces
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
                    onDynamicColorChange = onDynamicColorChange,
                    systemSurfaces = systemSurfaces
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
                LaunchedEffect(destinationApplied, uiState.activeAgentId, uiState.activeSessionId) {
                    if (destinationApplied) {
                        visibleChat = VisibleChat(backStackEntry.id, uiState.activeAgentId, uiState.activeSessionId)
                    }
                }
                DisposableEffect(backStackEntry.id) {
                    onDispose {
                        if (visibleChat?.entryId == backStackEntry.id) visibleChat = null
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
                    // A slow history refresh must not let a message go to the previous conversation.
                    composerReady = destinationApplied || (
                        uiState.activeAgentId == destination.agentId &&
                            (destination.sessionId == null || uiState.activeSessionId == destination.sessionId)
                        ),
                    contentBottomPadding = contentBottomPadding,
                    appearance = appearance,
                    dynamicColorSupported = dynamicColorSupported,
                    onThemeModeChange = onThemeModeChange,
                    onDynamicColorChange = onDynamicColorChange,
                    systemSurfaces = systemSurfaces
                )
            }
        }
    }

    AwwalUpdateDetailsSheet(updateBindings)

    val differentGatewayMessage = stringResource(R.string.launch_different_gateway)
    val unavailableMessage = stringResource(R.string.launch_conversation_unavailable)
    val latestOnLaunchConsumed by rememberUpdatedState(onLaunchConsumed)
    val latestValidator by rememberUpdatedState(launchValidator)
    LaunchedEffect(pendingLaunch, uiState.initialContentLoaded) {
        val request = pendingLaunch ?: return@LaunchedEffect
        // Wait for the first Room inbox emission so the gateway identity and agents are known.
        if (!uiState.initialContentLoaded) return@LaunchedEffect
        navController.routeConversationLaunch(
            request = request,
            uiState = uiState,
            validate = latestValidator,
            onIntent = onIntent,
            differentGatewayMessage = differentGatewayMessage,
            unavailableMessage = unavailableMessage
        )
        latestOnLaunchConsumed()
    }

    LaunchedEffect(
        uiState.pendingShareText,
        uiState.pendingShareAttachment?.id,
        uiState.pendingShareTarget
    ) {
        if (uiState.pendingShareText != null || uiState.pendingShareAttachment != null) {
            // T4-F2: a Direct Share target opens that Hermes conversation; the consumption gate
            // (Hermes + matching non-null session) is satisfied by the target session directly.
            val target = uiState.pendingShareTarget
            navController.navigateToChat(
                agentId = target?.agentId ?: "hermes",
                sessionId = target?.sessionId
            )
        }
    }
}

/** T4: the applied Chat back stack entry currently shown. */
private data class VisibleChat(val entryId: String, val agentId: String, val sessionId: String)

/**
 * T4 routing (spec 0.2): every launch goes through [navigateToChat], which replaces an open Chat
 * entry, so a launch never nests Chat history. Cold start: Home is the start destination, so the
 * stack is Home → Chat and Back returns Home (Navigation deep-link guide back-stack outcome).
 */
internal suspend fun NavHostController.routeConversationLaunch(
    request: ConversationLaunchRequest,
    uiState: ChatUiState,
    validate: suspend (ConversationKey) -> ConversationLaunchValidation,
    onIntent: (ChatIntent) -> Unit,
    differentGatewayMessage: String,
    unavailableMessage: String
) {
    fun returnHome() {
        if (currentBackStackEntry?.destination?.hasRoute<HomeDestination>() != true) {
            popBackStack(HomeDestination, inclusive = false)
        }
    }
    when (request) {
        is ConversationLaunchRequest.OpenConversation -> when (validate(request.key)) {
            ConversationLaunchValidation.VALID -> navigateToChat(request.key.agentId, request.key.sessionId)
            ConversationLaunchValidation.DIFFERENT_GATEWAY -> {
                returnHome()
                onIntent(ChatIntent.ShowInlineMessage(differentGatewayMessage))
            }
            ConversationLaunchValidation.UNAVAILABLE -> {
                returnHome()
                onIntent(ChatIntent.ShowInlineMessage(unavailableMessage))
            }
        }
        is ConversationLaunchRequest.NewChat -> {
            val agentIds = uiState.availableAgents.map { it.agentId }
            val defaultAgentId = when {
                uiState.activeAgentId in agentIds -> uiState.activeAgentId
                "hermes" in agentIds -> "hermes"
                else -> agentIds.firstOrNull()
            }
            if (defaultAgentId == null) {
                returnHome()
                onIntent(ChatIntent.ShowOnboarding)
            } else {
                navigateToChat(defaultAgentId, null)
                onIntent(ChatIntent.StartNewSession(defaultAgentId))
            }
        }
    }
}
