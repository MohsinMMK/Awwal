package com.universal.messenger.diagnostics

import com.universal.messenger.network.SetupDiscoverHermesDto
import com.universal.messenger.viewmodel.ChatUiState
import com.universal.messenger.viewmodel.GatewayConnectionStatus

enum class ReadinessStatus {
    Ready,
    NeedsSetup,
    InProgress,
    SkippedFree,
    Blocked
}

enum class ReadinessAction {
    OpenOnboarding,
    OpenGatewayFields,
    ConnectHermes,
    OpenAgents,
    OpenVault,
    RefreshGateway,
    ExportDiagnostics,
    None
}

data class ReadinessItem(
    val id: String,
    val title: String,
    val detail: String,
    val status: ReadinessStatus,
    val action: ReadinessAction = ReadinessAction.None
)

data class ProductionReadinessReport(
    val profile: String = FREE_ONLY_PROFILE,
    val items: List<ReadinessItem>,
    val readyCount: Int,
    val needsSetupCount: Int,
    val skippedCount: Int
)

const val FREE_ONLY_PROFILE =
    "Free-only: your VPS, domain, GitHub APK, and file-store gateway. No Firebase, Play Store, or paid SaaS."

fun buildProductionReadinessReport(
    uiState: ChatUiState,
    usesMockStreamFallback: Boolean
): ProductionReadinessReport {
    val hermes = uiState.setupDiscover?.hermes
    val gatewayKeyConfigured = uiState.gatewayApiKey.isNotBlank() || uiState.defaultGatewayApiKey.isNotBlank()
    val gatewayOnline = uiState.gatewayConnectionStatus == GatewayConnectionStatus.Online
    val hermesRegistered = uiState.availableAgents.any { it.agentId == "hermes" } ||
        hermes?.registered == true

    val items = listOf(
        readinessItem(
            id = "gateway-reachable",
            title = "Gateway reachable",
            detail = gatewayReachableDetail(uiState),
            status = when (uiState.gatewayConnectionStatus) {
                GatewayConnectionStatus.Online -> ReadinessStatus.Ready
                GatewayConnectionStatus.Checking -> ReadinessStatus.InProgress
                GatewayConnectionStatus.Offline -> ReadinessStatus.NeedsSetup
                GatewayConnectionStatus.Unknown -> ReadinessStatus.NeedsSetup
            },
            action = ReadinessAction.RefreshGateway
        ),
        readinessItem(
            id = "gateway-credentials",
            title = "Gateway access key saved",
            detail = if (gatewayKeyConfigured) {
                "Phone stores GATEWAY_API_KEY for authenticated setup and chat APIs."
            } else {
                "Save your gateway access key in Settings or complete the setup wizard."
            },
            status = if (gatewayKeyConfigured) ReadinessStatus.Ready else ReadinessStatus.NeedsSetup,
            action = if (gatewayKeyConfigured) ReadinessAction.None else ReadinessAction.OpenGatewayFields
        ),
        readinessItem(
            id = "hermes-bridge",
            title = "Hermes bridge configured",
            detail = hermesBridgeDetail(hermes, gatewayOnline),
            status = hermesBridgeStatus(hermes, gatewayOnline),
            action = ReadinessAction.RefreshGateway
        ),
        readinessItem(
            id = "hermes-upstream",
            title = "Hermes upstream healthy",
            detail = hermesUpstreamDetail(hermes, gatewayOnline),
            status = hermesUpstreamStatus(hermes, gatewayOnline),
            action = ReadinessAction.RefreshGateway
        ),
        readinessItem(
            id = "hermes-registered",
            title = "Hermes connected in app",
            detail = if (hermesRegistered) {
                "Hermes is registered on the gateway and available in Agents."
            } else {
                "Tap Add Hermes in the setup wizard or Agents tab."
            },
            status = if (hermesRegistered) ReadinessStatus.Ready else ReadinessStatus.NeedsSetup,
            action = if (hermesRegistered) ReadinessAction.None else ReadinessAction.ConnectHermes
        ),
        readinessItem(
            id = "mobile-onboarding",
            title = "Mobile setup wizard",
            detail = if (uiState.onboardingCompleted) {
                "Setup wizard completed. QR scan, paste, and deep links are supported."
            } else {
                "Run the guided wizard to connect gateway URL, key, and Hermes."
            },
            status = if (uiState.onboardingCompleted) ReadinessStatus.Ready else ReadinessStatus.NeedsSetup,
            action = ReadinessAction.OpenOnboarding
        ),
        readinessItem(
            id = "qr-scanner",
            title = "Setup QR scanner",
            detail = "CameraX + ML Kit scan from the setup wizard.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "keystore-secrets",
            title = "Gateway key encryption",
            detail = "Gateway access key is encrypted with Android Keystore on this device.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "message-retry",
            title = "Offline message retry",
            detail = "Failed sends queue with delivery status and WorkManager retry.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "action-approval",
            title = "Action approval sheet",
            detail = "Destructive SDUI actions require explicit approval before dispatch.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "session-management",
            title = "Session rename, pin, archive, delete",
            detail = "Chat options and Home inbox support rename, pin, archive, and delete.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "diagnostics-export",
            title = "Diagnostics export",
            detail = "Redacted support report from Settings.",
            status = ReadinessStatus.Ready,
            action = ReadinessAction.ExportDiagnostics
        ),
        readinessItem(
            id = "gateway-audit",
            title = "Gateway audit log",
            detail = if (uiState.auditEvents.isNotEmpty()) {
                "${uiState.auditEvents.size} recent events loaded from /api/audit/events."
            } else if (gatewayKeyConfigured && gatewayOnline) {
                "Authenticated audit API is available; no events yet."
            } else {
                "Connect gateway with a valid key to load recent server events."
            },
            status = when {
                uiState.auditEvents.isNotEmpty() -> ReadinessStatus.Ready
                gatewayKeyConfigured && gatewayOnline -> ReadinessStatus.InProgress
                else -> ReadinessStatus.NeedsSetup
            },
            action = ReadinessAction.RefreshGateway
        ),
        readinessItem(
            id = "strict-streaming",
            title = "Production strict streaming",
            detail = if (usesMockStreamFallback) {
                "Dev build allows local mock stream fallback."
            } else {
                "Staging/prod builds require a live gateway SSE stream."
            },
            status = if (usesMockStreamFallback) ReadinessStatus.InProgress else ReadinessStatus.Ready
        ),
        readinessItem(
            id = "local-notifications",
            title = "Local notifications",
            detail = "On-device channels alert when sends queue for WorkManager retry.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "photo-picker-share",
            title = "Gateway media upload",
            detail = if (usesMockStreamFallback) {
                "Photos, files, and voice attach through the gateway request API; dev fallback may still show mock responses."
            } else {
                "Photos, files, shared content, and voice recordings upload to the gateway before SSE streaming."
            },
            status = if (usesMockStreamFallback) ReadinessStatus.InProgress else ReadinessStatus.Ready
        ),
        readinessItem(
            id = "long-press-menu",
            title = "Long-press message menu",
            detail = "Copy, retry failed sends, and delete messages from the chat timeline.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "command-palette",
            title = "Command palette",
            detail = "Manifest-driven slash commands with args from the agent command API.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "inbox-search",
            title = "Inbox search",
            detail = "Home inbox filters conversations by title, preview, and agent name.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "vault-pairing",
            title = "Vault pairing tokens",
            detail = "Advanced server claim flow via Settings → Vault.",
            status = if (uiState.vaultPairingTokens.isNotEmpty() || uiState.vaultUnlocked) {
                ReadinessStatus.Ready
            } else {
                ReadinessStatus.InProgress
            },
            action = ReadinessAction.OpenVault
        ),
        readinessItem(
            id = "github-apk",
            title = "Free APK distribution",
            detail = "Install staging APK from GitHub Actions artifacts or Releases. No Play Store required.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "vps-file-store",
            title = "VPS file-store gateway",
            detail = "Run gateway on your VPS with JSON file persistence. Managed Postgres is optional, not required.",
            status = ReadinessStatus.Ready
        ),
        readinessItem(
            id = "fcm-push",
            title = "FCM push notifications",
            detail = "Skipped on free-only profile. Firebase project not required.",
            status = ReadinessStatus.SkippedFree
        ),
        readinessItem(
            id = "crashlytics",
            title = "Crashlytics",
            detail = "Skipped on free-only profile. Use diagnostics export instead.",
            status = ReadinessStatus.SkippedFree
        ),
        readinessItem(
            id = "play-store",
            title = "Play Store release track",
            detail = "Skipped on free-only profile. Distribute APK via GitHub.",
            status = ReadinessStatus.SkippedFree
        ),
        readinessItem(
            id = "paid-postgres",
            title = "Managed Postgres",
            detail = "Skipped on free-only profile. Gateway file store on VPS is enough.",
            status = ReadinessStatus.SkippedFree
        ),
        readinessItem(
            id = "release-signing",
            title = "Release signing",
            detail = "Generate a free local keystore for prod APKs when you are ready to ship.",
            status = ReadinessStatus.InProgress
        )
    )

    return ProductionReadinessReport(
        items = items,
        readyCount = items.count { it.status == ReadinessStatus.Ready },
        needsSetupCount = items.count { it.status == ReadinessStatus.NeedsSetup },
        skippedCount = items.count { it.status == ReadinessStatus.SkippedFree }
    )
}

private fun readinessItem(
    id: String,
    title: String,
    detail: String,
    status: ReadinessStatus,
    action: ReadinessAction = ReadinessAction.None
) = ReadinessItem(id, title, detail, status, action)

private fun gatewayReachableDetail(uiState: ChatUiState): String {
    val base = uiState.gatewayBaseUrl.ifBlank { uiState.defaultGatewayBaseUrl }
    return when (uiState.gatewayConnectionStatus) {
        GatewayConnectionStatus.Online -> "Gateway responded at $base."
        GatewayConnectionStatus.Checking -> "Checking $base…"
        GatewayConnectionStatus.Offline -> "Cannot reach $base. Verify URL, TLS, and VPS service."
        GatewayConnectionStatus.Unknown -> "Tap Check connection to probe the gateway."
    }
}

private fun hermesBridgeDetail(hermes: SetupDiscoverHermesDto?, gatewayOnline: Boolean): String = when {
    !gatewayOnline -> "Load gateway discover after the gateway is online."
    hermes == null -> "Discover response not loaded yet. Refresh gateway health."
    !hermes.bridgeEnabled -> "HERMES_BRIDGE_ENABLED is false on the gateway."
    hermes.bridgeReady -> "Bridge keys and upstream URL are configured server-side."
    else -> "Bridge is enabled but bridge/upstream keys need configuration on the VPS."
}

private fun hermesBridgeStatus(hermes: SetupDiscoverHermesDto?, gatewayOnline: Boolean): ReadinessStatus = when {
    !gatewayOnline || hermes == null -> ReadinessStatus.NeedsSetup
    !hermes.bridgeEnabled -> ReadinessStatus.Blocked
    hermes.bridgeReady -> ReadinessStatus.Ready
    else -> ReadinessStatus.NeedsSetup
}

private fun hermesUpstreamDetail(hermes: SetupDiscoverHermesDto?, gatewayOnline: Boolean): String = when {
    !gatewayOnline -> "Requires an online gateway."
    hermes == null -> "Refresh gateway health to load upstream status."
    !hermes.bridgeEnabled -> "Enable the Hermes bridge on the gateway first."
    hermes.upstreamHealthy -> "Hermes loopback upstream responded healthy."
    else -> "Gateway cannot reach Hermes on the VPS (check container, port :8642, HERMES_UPSTREAM_KEY)."
}

private fun hermesUpstreamStatus(hermes: SetupDiscoverHermesDto?, gatewayOnline: Boolean): ReadinessStatus = when {
    !gatewayOnline || hermes == null -> ReadinessStatus.NeedsSetup
    !hermes.bridgeEnabled -> ReadinessStatus.Blocked
    hermes.upstreamHealthy -> ReadinessStatus.Ready
    else -> ReadinessStatus.NeedsSetup
}
