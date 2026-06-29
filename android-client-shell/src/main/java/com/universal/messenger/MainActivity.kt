package com.universal.messenger

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.room.Room
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import com.universal.messenger.db.UniversalMessengerDatabase
import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.StreamSourceMode
import com.universal.messenger.ui.shell.HermesAppSection
import com.universal.messenger.ui.shell.HermesAppShell
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.viewmodel.ChatIntent
import com.universal.messenger.viewmodel.ChatViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.sse.SSE
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

class MainActivity : FragmentActivity() {
    private val chatViewModelFactory by lazy { ChatViewModelFactory(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = true
        val viewModel = ViewModelProvider(this, chatViewModelFactory)[ChatViewModel::class.java]

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            var currentSection by rememberSaveable { mutableStateOf(HermesAppSection.Home) }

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
                )
            }
        }
    }

    private fun promptVaultUnlock(onResult: (Boolean) -> Unit) {
        val allowedAuthenticators = BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        val canAuthenticate = BiometricManager.from(this).canAuthenticate(allowedAuthenticators)
        if (shouldBypassVaultPrompt(canAuthenticate)) {
            onResult(true)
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

internal fun shouldBypassVaultPrompt(canAuthenticate: Int): Boolean =
    canAuthenticate == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED

private class ChatViewModelFactory(
    private val activity: FragmentActivity
) : ViewModelProvider.Factory {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client = HttpClient(OkHttp) {
        install(SSE)
        install(ContentNegotiation) {
            json(json)
        }
    }

    private val database by lazy {
        Room.databaseBuilder(
            activity.applicationContext,
            UniversalMessengerDatabase::class.java,
            "universal_messenger.db"
        )
            .addMigrations(*UniversalMessengerDatabase.ALL_MIGRATIONS)
            .build()
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        if (modelClass.isAssignableFrom(ChatViewModel::class.java)) {
            val gatewayEndpoints = StreamProcessor.gatewayEndpoints(BuildConfig.AWWAL_GATEWAY_URL)
            return ChatViewModel(
                streamProcessor = StreamProcessor(
                    client = client,
                    json = json,
                    streamMode = if (BuildConfig.DEBUG) {
                        StreamSourceMode.GATEWAY_WITH_FALLBACK
                    } else {
                        StreamSourceMode.GATEWAY_STRICT
                    },
                    gatewayUrl = gatewayEndpoints.streamUrl,
                    agentsUrl = gatewayEndpoints.agentsUrl,
                    actionUrl = gatewayEndpoints.actionUrl,
                    vaultBaseUrl = gatewayEndpoints.vaultBaseUrl
                ),
                chatDao = database.chatDao()
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class ${modelClass.name}")
    }
}
