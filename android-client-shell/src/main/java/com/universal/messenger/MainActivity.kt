package com.universal.messenger

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.lifecycleScope
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Companion.biometricRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.registerForAuthenticationResult
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.app.NotificationManagerCompat
import com.universal.messenger.attachments.buildInputAttachment
import com.universal.messenger.conversations.ConversationKey
import com.universal.messenger.conversations.ConversationLaunchIntents
import com.universal.messenger.conversations.ConversationLaunchRequest
import com.universal.messenger.conversations.LaunchSource
import com.universal.messenger.db.AgentInboxSummary
import com.universal.messenger.viewmodel.ShareTarget
import com.universal.messenger.conversations.ConversationLaunchState
import com.universal.messenger.conversations.ConversationLaunchValidation
import com.universal.messenger.conversations.ConversationVisibility
import com.universal.messenger.conversations.ConversationVisibilityReporter
import com.universal.messenger.attachments.parseShareIntent
import com.universal.messenger.diagnostics.buildDiagnosticsReport
import com.universal.messenger.notifications.AwwalNotificationCenter
import com.universal.messenger.prefs.AgentPreferencesStore
import com.universal.messenger.prefs.AppearancePreferences
import com.universal.messenger.prefs.GatewayPreferences
import com.universal.messenger.prefs.SystemSurfacePreferences
import com.universal.messenger.prefs.CloudSessionStore
import com.universal.messenger.prefs.ComposerDraftStore
import com.universal.messenger.prefs.GatewayCooldownStore
import com.universal.messenger.network.AwwalCloudClient
import com.universal.messenger.network.ConnectionBundleParser
import com.universal.messenger.network.GatewayAuthProvider
import com.universal.messenger.network.GatewayHttpClientFactory
import com.universal.messenger.network.GatewayPairingClient
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.scanner.QrScannerActivity
import com.universal.messenger.ui.navigation.AwwalNavHost
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.ui.theme.applyApplicationNightMode
import com.universal.messenger.ui.theme.applyAwwalSystemBars
import com.universal.messenger.ui.theme.resolveDarkTheme
import com.universal.messenger.ui.theme.supportsDynamicColor
import com.universal.messenger.viewmodel.AppearanceViewModel
import com.universal.messenger.viewmodel.AppearanceViewModelFactory
import com.universal.messenger.ui.update.UpdateUiBindings
import com.universal.messenger.updater.UpdateAction
import com.universal.messenger.updater.UpdateEffect
import com.universal.messenger.updater.UpdateViewModel
import com.universal.messenger.updater.UpdateRunGate
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatViewModel
import com.universal.messenger.viewmodel.AndroidConnectionMessages
import com.universal.messenger.viewmodel.AndroidEditMessages
import com.universal.messenger.viewmodel.AccountSetupStage
import com.universal.messenger.viewmodel.AwwalSetupIntent
import com.universal.messenger.viewmodel.AwwalSetupViewModel
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import java.security.SecureRandom
import android.util.Base64
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import com.universal.messenger.work.AgentRetryWorker
import com.universal.messenger.model.isActive
import kotlinx.serialization.json.Json

class MainActivity : ComponentActivity() {
    private val chatViewModelFactory by lazy { ChatViewModelFactory(this) }
    private val launchState by lazy { ViewModelProvider(this)[ConversationLaunchState::class.java] }
    private lateinit var setupViewModel: AwwalSetupViewModel
    private var sharedContentJob: Job? = null

    // Registered unconditionally so a result still arrives when the activity is recreated while the
    // system prompt is open.
    private val vaultUnlockLauncher = registerForAuthenticationResult(
        object : AuthenticationResultCallback {
            override fun onAuthResult(result: AuthenticationResult) {
                if (result is AuthenticationResult.Success) {
                    ViewModelProvider(this@MainActivity, chatViewModelFactory)[ChatViewModel::class.java]
                        .handleIntent(ChatIntent.UnlockVault)
                }
            }
        }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val viewModel = ViewModelProvider(this, chatViewModelFactory)[ChatViewModel::class.java]
        val updateViewModel = ViewModelProvider(this)[UpdateViewModel::class.java]
        // The applier outlives this activity inside the retained ViewModel, so it captures only
        // the application context (never `this`; see the ViewModel overview guide).
        val appContext = applicationContext
        val appearanceViewModel = ViewModelProvider(
            this,
            AppearanceViewModelFactory(AppearancePreferences(appContext)) { mode ->
                applyApplicationNightMode(appContext, mode)
            }
        )[AppearanceViewModel::class.java]
        setupViewModel = ViewModelProvider(
            this,
            AwwalSetupViewModelFactory(this, viewModel)
        )[AwwalSetupViewModel::class.java]
        handleCloudAuthIntent(intent, setupViewModel)
        // A recreated activity keeps these requests in the ViewModel; parsing the same intent again
        // after a configuration change would re-deliver a used link or overwrite an edited share.
        if (savedInstanceState == null) {
            handleConnectionIntent(intent, viewModel)
            handleShareIntent(intent, viewModel)
            offerLaunch(intent)
        }
        // T4-F2: re-check and re-publish dynamic shortcuts on launch (best-practices guide).
        (application as AwwalApplication).conversationSurfaces.ensureSyncStarted()
        val canPinShortcuts = (application as AwwalApplication).conversationSurfaces.shortcuts.isPinSupported()
        val systemSurfacePreferences = SystemSurfacePreferences(applicationContext)
        // T4-F1 (spec 0.1): the conversation on screen counts only while RESUMED. ON_PAUSE clears it
        // synchronously here, not from composition (Compose pauses its frame clock at ON_STOP).
        val visibilityReporter = ConversationVisibilityReporter { visible ->
            applyVisibleConversation(viewModel, visible)
        }
        lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onResume(owner: LifecycleOwner) = visibilityReporter.onResume()
                override fun onPause(owner: LifecycleOwner) = visibilityReporter.onPause()
            }
        )

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val setupState by setupViewModel.state.collectAsStateWithLifecycle()
            val updateState by updateViewModel.state.collectAsStateWithLifecycle()
            // T5-F4: wait for the first DataStore read (a few ms) so the first frame already uses
            // the chosen theme; avoids a brand -> dynamic or light -> dark flash.
            val appearance = appearanceViewModel.settings.collectAsStateWithLifecycle().value
                ?: return@setContent
            androidx.compose.runtime.LaunchedEffect(setupState.stage) {
                if (setupState.stage == AccountSetupStage.PAIRED) {
                    viewModel.handleIntent(ChatIntent.CompleteOnboarding)
                    viewModel.handleIntent(ChatIntent.DismissOnboarding)
                }
            }
            val darkTheme = resolveDarkTheme(appearance.themeMode, isSystemInDarkTheme())
            // T5-F4: system bar scrims and icons follow the resolved app theme (also on API 26-30,
            // where the platform uiMode ignores the in-app choice).
            DisposableEffect(darkTheme) {
                applyAwwalSystemBars(darkTheme)
                onDispose {}
            }
            ReportDrawnWhen { uiState.initialContentLoaded }
            val qrScannerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    val setupLink = result.data?.getStringExtra(QrScannerActivity.EXTRA_SETUP_LINK).orEmpty()
                    if (setupLink.isNotBlank()) {
                        viewModel.handleIntent(ChatIntent.StageConnectionLink(setupLink))
                    }
                }
            }
            var deliveryNotificationsEnabled by remember {
                mutableStateOf(areDeliveryNotificationsEnabled())
            }
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        deliveryNotificationsEnabled = areDeliveryNotificationsEnabled()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) {
                deliveryNotificationsEnabled = areDeliveryNotificationsEnabled()
            }
            val updatePermissionLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) {
                updateViewModel.onInstallPermissionResult()
            }
            androidx.compose.runtime.LaunchedEffect(updateViewModel) {
                updateViewModel.effects.collectLatest { effect ->
                    when (effect) {
                        UpdateEffect.RequestInstallPermission -> updatePermissionLauncher.launch(
                            UpdateViewModel.permissionSettingsIntent(packageName)
                        )
                    }
                }
            }
            val hasActiveRun = uiState.streamingState.isActive() || uiState.activeRunId != null
            androidx.compose.runtime.LaunchedEffect(hasActiveRun) {
                updateViewModel.setActiveRun(hasActiveRun)
            }
            val latestHasActiveRun by rememberUpdatedState(hasActiveRun)
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> updateViewModel.onHostResumed(latestHasActiveRun)
                        Lifecycle.Event.ON_PAUSE -> updateViewModel.onHostPaused()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    updateViewModel.onHostResumed(latestHasActiveRun)
                }
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            val guardedChatIntent: (ChatIntent) -> Unit = { chatIntent ->
                val startsNewRun = chatIntent is ChatIntent.SendMessage ||
                    chatIntent is ChatIntent.ExecuteSlashCommand ||
                    chatIntent is ChatIntent.RetryMessage ||
                    chatIntent is ChatIntent.RetryRun
                if (startsNewRun && updateState.blocksNewRuns) {
                    updateViewModel.handle(UpdateAction.ShowDetails)
                } else {
                    viewModel.handleIntent(chatIntent)
                }
            }

            val pendingLaunch by launchState.pending.collectAsStateWithLifecycle()
            val showWidgetPreviews by systemSurfacePreferences.showWidgetPreviews
                .collectAsStateWithLifecycle(initialValue = true)
            UniversalMessengerTheme(darkTheme = darkTheme, dynamicColor = appearance.dynamicColor) {
                AwwalNavHost(
                    uiState = uiState,
                    accountSetupState = setupState,
                    googleSignInConfigured = BuildConfig.AWWAL_CLOUD_GOOGLE_WEB_CLIENT_ID.isNotBlank(),
                    onAccountSetupIntent = setupViewModel::handleIntent,
                    onGoogleSignIn = { launchGoogleSignIn(setupViewModel) },
                    onCopyInstallationCommand = ::copyInstallationCommand,
                    onIntent = guardedChatIntent,
                    onUnlockVault = ::promptVaultUnlock,
                    onScanSetupQr = {
                        qrScannerLauncher.launch(Intent(this@MainActivity, QrScannerActivity::class.java))
                    },
                    onExportDiagnostics = {
                        shareDiagnosticsReport(uiState)
                    },
                    onShareConversation = { text ->
                        shareConversationText(text)
                    },
                    deliveryNotificationsEnabled = deliveryNotificationsEnabled,
                    onRequestDeliveryNotifications = {
                        if (
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                            ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            openNotificationSettings()
                        } else {
                            val preferences = getSharedPreferences(
                                NOTIFICATION_PERMISSION_PREFERENCES,
                                MODE_PRIVATE
                            )
                            val requestedBefore = preferences.getBoolean(
                                NOTIFICATION_PERMISSION_REQUESTED,
                                false
                            )
                            if (
                                requestedBefore &&
                                !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                            ) {
                                openNotificationSettings()
                            } else {
                                preferences.edit {
                                    putBoolean(NOTIFICATION_PERMISSION_REQUESTED, true)
                                }
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    },
                    updateBindings = UpdateUiBindings(
                        state = updateState,
                        onAction = updateViewModel::handle
                    ),
                    appearance = appearance,
                    dynamicColorSupported = supportsDynamicColor(Build.VERSION.SDK_INT),
                    onThemeModeChange = appearanceViewModel::setThemeMode,
                    onDynamicColorChange = appearanceViewModel::setDynamicColor,
                    pendingLaunch = pendingLaunch,
                    onLaunchConsumed = launchState::consume,
                    // T4-F1: navigation half of the visibility signal; the lifecycle half is the
                    // observer registered in onCreate (outside composition).
                    onVisibleConversationChanged = visibilityReporter::onNavigation,
                    launchValidator = ::validateLaunch,
                    canPinShortcuts = canPinShortcuts,
                    onPinConversationShortcut = { summary -> pinConversationShortcut(viewModel, summary) },
                    showWidgetPreviews = showWidgetPreviews,
                    onShowWidgetPreviewsChange = { show ->
                        // The widget refreshes through ConversationSurfaces' sync (debounced 1 s).
                        lifecycleScope.launch { systemSurfacePreferences.setShowWidgetPreviews(show) }
                    }
                )
            }
        }
    }

    /** Applies the effective visible conversation (or null) to the ViewModel, the process and the system. */
    private fun applyVisibleConversation(viewModel: ChatViewModel, visible: Pair<String, String>?) {
        viewModel.handleIntent(ChatIntent.ConversationVisibilityChanged(visible?.first, visible?.second))
        val key = visible?.let { (agentId, sessionId) -> viewModel.conversationKeyFor(agentId, sessionId) }
        ConversationVisibility.update(key)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Activity.setLocusContext is API 30 (api-versions.xml: since="30"; LocusId itself is
            // API 29). Annotates the in-app conversation for the system (conversations guide).
            setLocusContext(key?.locusId()?.toLocusId(), null)
        }
    }

    /** Direct Share targets are handled by [handleShareIntent], not as navigation launches. */
    private fun offerLaunch(intent: Intent?) {
        val request = ConversationLaunchIntents.parse(this, intent) ?: return
        if (request.source == LaunchSource.SHARE_TARGET) return
        launchState.offer(request)
    }

    /** T4-F2: Home row menu → launcher pin request (the system shows its own confirmation). */
    private fun pinConversationShortcut(viewModel: ChatViewModel, summary: AgentInboxSummary) {
        val key = viewModel.conversationKeyFor(summary.agentId, summary.sessionId) ?: return
        val agentName = viewModel.uiState.value.agentAliases[summary.agentId]?.takeIf { it.isNotBlank() }
            ?: summary.agentName
        (application as AwwalApplication).conversationSurfaces.shortcuts
            .requestPin(key, agentName, summary.sessionTitle)
    }

    /** T4 0.2: a launch opens only an existing conversation of the active gateway. */
    private suspend fun validateLaunch(key: ConversationKey): ConversationLaunchValidation =
        withContext(Dispatchers.IO) {
            val surfaces = (application as AwwalApplication).conversationSurfaces
            val active = runCatching { surfaces.resolver.current() }.getOrNull()
            when {
                active?.configId != key.gatewayConfigId -> ConversationLaunchValidation.DIFFERENT_GATEWAY
                surfaces.dao.getSession(key.gatewayConfigId, key.agentId, key.sessionId) == null ->
                    ConversationLaunchValidation.UNAVAILABLE
                else -> ConversationLaunchValidation.VALID
            }
        }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // singleTop: notification / shortcut / widget launches into a running task arrive here.
        offerLaunch(intent)
        ViewModelProvider(this, chatViewModelFactory)[ChatViewModel::class.java].let { viewModel ->
            handleConnectionIntent(intent, viewModel)
            if (::setupViewModel.isInitialized) handleCloudAuthIntent(intent, setupViewModel)
            handleShareIntent(intent, viewModel)
        }
    }

    override fun onStop() {
        ViewModelProvider(this, chatViewModelFactory)[ChatViewModel::class.java]
            .handleIntent(ChatIntent.LockVault)
        super.onStop()
    }

    private fun handleShareIntent(intent: Intent?, viewModel: ChatViewModel) {
        val payload = parseShareIntent(intent) ?: return
        // T4-F2 Direct Share: EXTRA_SHORTCUT_ID names a Hermes conversation shortcut.
        val shareRequest = ConversationLaunchIntents.parse(this, intent)
            as? ConversationLaunchRequest.OpenConversation
        sharedContentJob?.cancel()
        sharedContentJob = lifecycleScope.launch {
            val attachment = withContext(Dispatchers.IO) {
                payload.streamUri?.let { buildInputAttachment(applicationContext, it, payload.mimeType) }
            }
            val target = shareRequest?.key
                ?.takeIf { it.agentId == "hermes" && validateLaunch(it) == ConversationLaunchValidation.VALID }
                ?.let { ShareTarget(it.agentId, it.sessionId) }
            viewModel.handleIntent(
                ChatIntent.ApplySharedContent(text = payload.text, attachment = attachment, target = target)
            )
            if (shareRequest != null && target == null) {
                viewModel.handleIntent(ChatIntent.ShowInlineMessage(getString(R.string.share_target_unavailable)))
            }
            if (payload.streamUri != null && attachment == null) {
                viewModel.handleIntent(ChatIntent.ShowInlineMessage("The shared file could not be read. Share it again with access permission."))
            }
        }
    }

    private fun shareConversationText(text: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Awwal conversation")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(sendIntent, "Share conversation"))
    }

    private fun areDeliveryNotificationsEnabled(): Boolean {
        val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        return permissionGranted && NotificationManagerCompat.from(this).areNotificationsEnabled()
    }

    private fun openNotificationSettings() {
        val settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        startActivity(settingsIntent)
    }

    private fun handleConnectionIntent(intent: Intent?, viewModel: ChatViewModel) {
        val bundle = ConnectionBundleParser.parseExternalIntent(intent?.data) ?: return
        if (bundle.setupCode.isNotBlank()) {
            viewModel.handleIntent(ChatIntent.StageConnectionLink(intent?.dataString.orEmpty()))
        }
    }

    private fun handleCloudAuthIntent(intent: Intent?, setupViewModel: AwwalSetupViewModel) {
        val data = intent?.data ?: return
        if (
            data.scheme == "https" &&
            data.host == "cloud.awwal.khanect.com" &&
            data.path == "/auth/email/complete/app"
        ) {
            val token = data.getQueryParameter("token").orEmpty()
            val state = data.getQueryParameter("state").orEmpty()
            if (token.isNotBlank()) {
                setupViewModel.handleIntent(AwwalSetupIntent.CompleteEmail(token, state))
                intent.data = null
            }
        }
    }

    private fun launchGoogleSignIn(setupViewModel: AwwalSetupViewModel) {
        val clientId = BuildConfig.AWWAL_CLOUD_GOOGLE_WEB_CLIENT_ID
        if (clientId.isBlank()) {
            setupViewModel.handleIntent(
                AwwalSetupIntent.ExternalError("Google sign-in is not configured for this build.")
            )
            return
        }
        val nonce = secureNonce()
        // Lets Credential Manager outlive a configuration change without holding this activity.
        val credentialContext = MutableContextWrapper(this)
        lifecycleScope.launch {
            try {
                val option = GetSignInWithGoogleOption.Builder(clientId)
                    .setNonce(nonce)
                    .build()
                val result = CredentialManager.create(this@MainActivity).getCredential(
                    context = credentialContext,
                    request = GetCredentialRequest.Builder()
                        .addCredentialOption(option)
                        .build()
                )
                val credential = result.credential
                if (
                    credential !is CustomCredential ||
                    credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    setupViewModel.handleIntent(
                        AwwalSetupIntent.ExternalError(
                            "Google did not return a supported sign-in credential."
                        )
                    )
                    return@launch
                }
                val google = GoogleIdTokenCredential.createFrom(credential.data)
                setupViewModel.handleIntent(
                    AwwalSetupIntent.CompleteGoogle(google.idToken, nonce)
                )
            } catch (_: GetCredentialCancellationException) {
                // Cancellation is an intentional user choice; keep the setup sheet usable.
                return@launch
            } catch (_: NoCredentialException) {
                setupViewModel.handleIntent(
                    AwwalSetupIntent.ExternalError(
                        "No eligible Google account is available. Add an account or use Advanced recovery."
                    )
                )
            } catch (_: GetCredentialProviderConfigurationException) {
                setupViewModel.handleIntent(
                    AwwalSetupIntent.ExternalError(
                        "Google sign-in is not configured correctly for this build."
                    )
                )
            } catch (_: GetCredentialUnsupportedException) {
                setupViewModel.handleIntent(
                    AwwalSetupIntent.ExternalError(
                        "Google sign-in is unavailable on this device. Use Advanced recovery."
                    )
                )
            } catch (_: GetCredentialInterruptedException) {
                setupViewModel.handleIntent(
                    AwwalSetupIntent.ExternalError(
                        "Google sign-in was interrupted. Try again."
                    )
                )
            } catch (_: GoogleIdTokenParsingException) {
                setupViewModel.handleIntent(
                    AwwalSetupIntent.ExternalError(
                        "Google returned an invalid credential. Try again."
                    )
                )
            } catch (_: GetCredentialException) {
                setupViewModel.handleIntent(
                    AwwalSetupIntent.ExternalError(
                        "Google sign-in could not be completed. Try again."
                    )
                )
            } finally {
                credentialContext.baseContext = applicationContext
            }
        }
    }

    private fun secureNonce(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(
            bytes,
            Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING
        )
    }

    private fun copyInstallationCommand(command: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Awwal VPS installation command", command))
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

    private fun promptVaultUnlock() {
        val canAuthenticate = BiometricManager.from(this)
            .canAuthenticate(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        if (canAuthenticate != BIOMETRIC_SUCCESS) return
        vaultUnlockLauncher.launch(
            biometricRequest(
                title = "Unlock Vault",
                AuthenticationRequest.Biometric.Fallback.DeviceCredential
            ) {
                setSubtitle("Use biometrics or device credential to mint pairing keys.")
                setMinStrength(AuthenticationRequest.Biometric.Strength.Class3())
            }
        )
    }

    private companion object {
        const val NOTIFICATION_PERMISSION_PREFERENCES = "awwal_notification_permission"
        const val NOTIFICATION_PERMISSION_REQUESTED = "requested"
    }
}

private class AwwalSetupViewModelFactory(
    private val activity: ComponentActivity,
    private val chatViewModel: ChatViewModel
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        if (modelClass.isAssignableFrom(AwwalSetupViewModel::class.java)) {
            val context = activity.applicationContext
            return AwwalSetupViewModel(
                cloud = AwwalCloudClient(BuildConfig.AWWAL_CLOUD_URL),
                pairing = GatewayPairingClient(),
                cloudSessionStore = CloudSessionStore(context),
                gatewayPreferences = GatewayPreferences(context),
                defaultGatewayUrl = BuildConfig.AWWAL_GATEWAY_URL,
                defaultGatewayCredential = BuildConfig.AWWAL_GATEWAY_API_KEY,
                activateDeviceCredential = chatViewModel::activateDeviceCredential
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class ${modelClass.name}")
    }
}

private class ChatViewModelFactory(
    activity: ComponentActivity
) : ViewModelProvider.Factory {
    private val applicationContext = activity.applicationContext

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val gatewayAuthProvider = GatewayAuthProvider(
        initialApiKey = BuildConfig.AWWAL_GATEWAY_API_KEY,
        initialGatewayBaseUrl = BuildConfig.AWWAL_GATEWAY_URL
    )

    private val client by lazy {
        GatewayHttpClientFactory.create(
            json = json,
            gatewayApiKey = BuildConfig.AWWAL_GATEWAY_API_KEY,
            gatewayBaseUrl = BuildConfig.AWWAL_GATEWAY_URL,
            authProvider = gatewayAuthProvider
        )
    }

    private val streamClient by lazy {
        GatewayHttpClientFactory.createStreaming(
            json = json,
            gatewayApiKey = BuildConfig.AWWAL_GATEWAY_API_KEY,
            gatewayBaseUrl = BuildConfig.AWWAL_GATEWAY_URL,
            authProvider = gatewayAuthProvider
        )
    }


    private val setupClient by lazy { GatewayHttpClientFactory.create(json = json) }

    private val database by lazy {
        (applicationContext as AwwalApplication).database
    }

    private val gatewayPreferences by lazy {
        GatewayPreferences(applicationContext)
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        if (modelClass.isAssignableFrom(ChatViewModel::class.java)) {
            val defaultGatewayBaseUrl = BuildConfig.AWWAL_GATEWAY_URL
            val gatewayEndpoints = StreamProcessor.gatewayEndpoints(defaultGatewayBaseUrl)
            var createdViewModel: ChatViewModel? = null
            val viewModel = ChatViewModel(
                streamProcessor = StreamProcessor(
                    client = client,
                    streamClient = streamClient,
                    json = json,
                    gatewayUrl = gatewayEndpoints.streamUrl,
                    agentsUrl = gatewayEndpoints.agentsUrl,
                    actionUrl = gatewayEndpoints.actionUrl,
                    vaultBaseUrl = gatewayEndpoints.vaultBaseUrl,
                    setupClient = setupClient
                ),
                gatewayAuthProvider = gatewayAuthProvider,
                chatDao = database.chatDao(),
                gatewayPreferences = gatewayPreferences,
                defaultGatewayBaseUrl = defaultGatewayBaseUrl,
                defaultGatewayApiKey = BuildConfig.AWWAL_GATEWAY_API_KEY,
                retryScheduler = { messageId, gatewayBaseUrl, gatewayConfigId ->
                    AgentRetryWorker.enqueue(
                        context = applicationContext,
                        messageId = messageId,
                        gatewayBaseUrl = gatewayBaseUrl,
                        gatewayConfigId = gatewayConfigId,
                        // T6-F2: never schedule the resend before the gateway's Retry-After.
                        initialDelayMillis = createdViewModel?.sendCooldownRemainingMillis() ?: 0L
                    )
                },
                retryWorkCanceller = { messageId ->
                    AgentRetryWorker.cancel(applicationContext, messageId)
                },
                onGatewayChanged = {
                    AgentRetryWorker.cancelAll(applicationContext)
                },
                deliveryNotifier = { agentName, preview, queued ->
                    val center = AwwalNotificationCenter.from(applicationContext)
                    if (queued) {
                        center.notifyMessageQueued(agentName, preview)
                    } else {
                        center.notifyMessageFailed(agentName, preview)
                    }
                },
                composerDraftStore = ComposerDraftStore(applicationContext),
                newRunBlockReason = { UpdateRunGate.blockReason },
                closeNetworkClients = {
                    client.close()
                    streamClient.close()
                    setupClient.close()
                },
                cooldownStore = GatewayCooldownStore(applicationContext),
                connectionMessages = AndroidConnectionMessages(applicationContext),
                editMessages = AndroidEditMessages(applicationContext),
                connectivityObserver = (applicationContext as AwwalApplication).connectivityObserver,
                agentPreferencesStore = AgentPreferencesStore(applicationContext),
                surfaceEvents = (applicationContext as AwwalApplication).conversationSurfaces,
                presentationContext = kotlinx.coroutines.Dispatchers.Default
            )
            createdViewModel = viewModel
            return viewModel as T
        }
        throw IllegalArgumentException("Unknown ViewModel class ${modelClass.name}")
    }
}
