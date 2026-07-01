package com.universal.messenger

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import com.universal.messenger.attachments.buildInputAttachment
import com.universal.messenger.attachments.parseShareIntent
import com.universal.messenger.diagnostics.buildDiagnosticsReport
import com.universal.messenger.notifications.AwwalNotificationCenter
import com.universal.messenger.prefs.GatewayPreferences
import com.universal.messenger.network.ConnectionBundleParser
import com.universal.messenger.network.GatewayAuthProvider
import com.universal.messenger.network.GatewayHttpClientFactory
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.StreamSourceMode
import com.universal.messenger.scanner.QrScannerActivity
import com.universal.messenger.ui.shell.HermesAppSection
import com.universal.messenger.ui.shell.HermesAppShell
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatViewModel
import com.universal.messenger.work.AgentRetryWorker
import kotlinx.serialization.json.Json

class MainActivity : FragmentActivity() {
    private val chatViewModelFactory by lazy { ChatViewModelFactory(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = true
        val viewModel = ViewModelProvider(this, chatViewModelFactory)[ChatViewModel::class.java]
        handleConnectionIntent(intent, viewModel)
        handleShareIntent(intent, viewModel)
        requestNotificationPermissionIfNeeded()

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            var currentSection by rememberSaveable { mutableStateOf(HermesAppSection.Home) }
            LaunchedEffect(uiState.pendingShareText, uiState.pendingShareAttachment) {
                if (uiState.pendingShareText != null || uiState.pendingShareAttachment != null) {
                    currentSection = HermesAppSection.Chat
                }
            }
            val qrScannerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    val setupLink = result.data?.getStringExtra(QrScannerActivity.EXTRA_SETUP_LINK).orEmpty()
                    if (setupLink.isNotBlank()) {
                        viewModel.handleIntent(ChatIntent.ApplyConnectionLink(setupLink))
                        viewModel.handleIntent(ChatIntent.ShowOnboarding)
                    }
                }
            }

            UniversalMessengerTheme(darkTheme = false) {
                HermesAppShell(
                    uiState = uiState,
                    currentSection = currentSection,
                    onSectionChange = { currentSection = it },
                    onIntent = { intent ->
                        viewModel.handleIntent(intent)
                        when (intent) {
                            is ChatIntent.OpenChat -> currentSection = HermesAppSection.Chat
                            ChatIntent.OpenHome -> currentSection = HermesAppSection.Home
                            ChatIntent.OpenAgents -> currentSection = HermesAppSection.Agents
                            ChatIntent.OpenVault -> currentSection = HermesAppSection.Vault
                            ChatIntent.OpenSettings -> currentSection = HermesAppSection.Settings
                            else -> Unit
                        }
                    },
                    onUnlockVault = {
                        promptVaultUnlock { unlocked ->
                            if (unlocked) {
                                viewModel.handleIntent(ChatIntent.UnlockVault)
                            }
                        }
                    },
                    onScanSetupQr = {
                        qrScannerLauncher.launch(Intent(this@MainActivity, QrScannerActivity::class.java))
                    },
                    onExportDiagnostics = {
                        shareDiagnosticsReport(uiState)
                    },
                    onShareConversation = { text ->
                        shareConversationText(text)
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ViewModelProvider(this, chatViewModelFactory)[ChatViewModel::class.java].let { viewModel ->
            handleConnectionIntent(intent, viewModel)
            handleShareIntent(intent, viewModel)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun handleShareIntent(intent: Intent?, viewModel: ChatViewModel) {
        val payload = parseShareIntent(intent) ?: return
        val attachment = payload.streamUri?.let { uri ->
            buildInputAttachment(this, uri, payload.mimeType)
        }
        viewModel.handleIntent(
            ChatIntent.ApplySharedContent(
                text = payload.text,
                attachment = attachment
            )
        )
        viewModel.handleIntent(ChatIntent.OpenChat(agentId = "hermes"))
    }

    private fun shareConversationText(text: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Awwal conversation")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(sendIntent, "Share conversation"))
    }

    private fun handleConnectionIntent(intent: Intent?, viewModel: ChatViewModel) {
        val bundle = ConnectionBundleParser.parseDeepLink(intent?.data) ?: return
        if (bundle.setupCode.isNotBlank()) {
            viewModel.handleIntent(ChatIntent.ApplyConnectionLink(intent?.dataString.orEmpty()))
            viewModel.handleIntent(ChatIntent.ShowOnboarding)
            return
        }
        if (bundle.gatewayUrl.isNotBlank()) {
            viewModel.handleIntent(
                ChatIntent.ApplyConnectionBundle(
                    gatewayUrl = bundle.gatewayUrl,
                    gatewayApiKey = bundle.gatewayApiKey,
                    agentId = bundle.agentId
                )
            )
            viewModel.handleIntent(ChatIntent.ShowOnboarding)
        }
    }

    private fun shareDiagnosticsReport(uiState: com.universal.messenger.viewmodel.ChatUiState) {
        val report = buildDiagnosticsReport(
            uiState = uiState,
            appVersion = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            packageName = packageName,
            sdkInt = Build.VERSION.SDK_INT
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Awwal diagnostics")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        startActivity(Intent.createChooser(sendIntent, "Export diagnostics"))
    }

    private fun promptVaultUnlock(onResult: (Boolean) -> Unit) {
        val allowedAuthenticators = BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        val canAuthenticate = BiometricManager.from(this).canAuthenticate(allowedAuthenticators)
        if (shouldBypassVaultPrompt(canAuthenticate)) {
            onResult(true)
            return
        }
        if (canAuthenticate != BIOMETRIC_SUCCESS) {
            onResult(false)
            return
        }
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onResult(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(false)
                }

                override fun onAuthenticationFailed() {
                    onResult(false)
                }
            }
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Vault")
            .setSubtitle("Use biometrics or device credential to mint pairing keys.")
            .setAllowedAuthenticators(allowedAuthenticators)
            .build()
        prompt.authenticate(promptInfo)
    }
}

internal fun shouldBypassVaultPrompt(canAuthenticate: Int): Boolean = false

private class ChatViewModelFactory(
    private val activity: FragmentActivity
) : ViewModelProvider.Factory {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val gatewayAuthProvider = GatewayAuthProvider(BuildConfig.AWWAL_GATEWAY_API_KEY)

    private val client = GatewayHttpClientFactory.create(
        json = json,
        gatewayApiKey = BuildConfig.AWWAL_GATEWAY_API_KEY,
        authProvider = gatewayAuthProvider
    )

    private val database by lazy {
        (activity.applicationContext as AwwalApplication).database
    }

    private val gatewayPreferences by lazy {
        GatewayPreferences(activity.applicationContext)
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        if (modelClass.isAssignableFrom(ChatViewModel::class.java)) {
            val defaultGatewayBaseUrl = BuildConfig.AWWAL_GATEWAY_URL
            val gatewayEndpoints = StreamProcessor.gatewayEndpoints(defaultGatewayBaseUrl)
            return ChatViewModel(
                streamProcessor = StreamProcessor(
                    client = client,
                    json = json,
                    streamMode = if (BuildConfig.AWWAL_ALLOW_MOCK_STREAM_FALLBACK) {
                        StreamSourceMode.GATEWAY_WITH_FALLBACK
                    } else {
                        StreamSourceMode.GATEWAY_STRICT
                    },
                    gatewayUrl = gatewayEndpoints.streamUrl,
                    agentsUrl = gatewayEndpoints.agentsUrl,
                    actionUrl = gatewayEndpoints.actionUrl,
                    vaultBaseUrl = gatewayEndpoints.vaultBaseUrl
                ),
                gatewayAuthProvider = gatewayAuthProvider,
                chatDao = database.chatDao(),
                gatewayPreferences = gatewayPreferences,
                defaultGatewayBaseUrl = defaultGatewayBaseUrl,
                defaultGatewayApiKey = BuildConfig.AWWAL_GATEWAY_API_KEY,
                usesMockStreamFallback = BuildConfig.AWWAL_ALLOW_MOCK_STREAM_FALLBACK,
                retryScheduler = { messageId -> AgentRetryWorker.enqueue(activity.applicationContext, messageId) },
                deliveryNotifier = { agentName, preview, queued ->
                    val center = AwwalNotificationCenter.from(activity)
                    if (queued) {
                        center.notifyMessageQueued(agentName, preview)
                    } else {
                        center.notifyMessageFailed(agentName, preview)
                    }
                }
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class ${modelClass.name}")
    }
}
