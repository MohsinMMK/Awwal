package com.universal.messenger.viewmodel

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universal.messenger.network.AwwalCloudClient
import com.universal.messenger.network.CloudAccountDto
import com.universal.messenger.network.CloudSessionDto
import com.universal.messenger.network.GatewayCredentialBundle
import com.universal.messenger.network.GatewayPairingClient
import com.universal.messenger.network.GatewaySummaryDto
import com.universal.messenger.network.GatewayUrlPolicy
import com.universal.messenger.network.InstallationDto
import com.universal.messenger.network.InstallationRequest
import com.universal.messenger.network.PairingGrantRequest
import com.universal.messenger.prefs.CloudSessionStore
import com.universal.messenger.prefs.GatewayCredentialKind
import com.universal.messenger.prefs.GatewayPreferences
import com.universal.messenger.prefs.StoredCloudSession
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.statement.bodyAsText
import java.util.Locale
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class AccountSetupStage {
    RESTORING_SESSION,
    SIGNED_OUT,
    EMAIL_SENT,
    ACCOUNT_READY,
    INSTALLATION_CREATED,
    INSTALLING,
    CONNECTING,
    PAIRED
}

data class AwwalSetupState(
    val stage: AccountSetupStage = AccountSetupStage.RESTORING_SESSION,
    val account: CloudAccountDto? = null,
    val installation: InstallationDto? = null,
    val gateway: GatewaySummaryDto? = null,
    val busy: Boolean = false,
    val showAdvancedRecovery: Boolean = false,
    val error: String? = null
)

sealed interface AwwalSetupIntent {
    data class StartEmail(val email: String) : AwwalSetupIntent
    data class CompleteEmail(val token: String, val state: String) : AwwalSetupIntent
    data class CompleteGoogle(val idToken: String, val nonce: String) : AwwalSetupIntent
    data class CreateInstallation(
        val domain: String,
        val mode: String
    ) : AwwalSetupIntent
    data object RefreshInstallation : AwwalSetupIntent
    data object ConnectGateway : AwwalSetupIntent
    data object SignOut : AwwalSetupIntent
    data class ShowAdvancedRecovery(val show: Boolean) : AwwalSetupIntent
    data class ExternalError(val message: String) : AwwalSetupIntent
    data object ClearError : AwwalSetupIntent
}

class AwwalSetupViewModel(
    private val cloud: AwwalCloudClient,
    private val pairing: GatewayPairingClient,
    private val cloudSessionStore: CloudSessionStore,
    private val gatewayPreferences: GatewayPreferences,
    private val defaultGatewayUrl: String,
    private val defaultGatewayCredential: String,
    private val activateDeviceCredential: suspend (GatewayCredentialBundle) -> Unit
) : ViewModel() {
    private val _state = MutableStateFlow(AwwalSetupState())
    val state: StateFlow<AwwalSetupState> = _state.asStateFlow()
    private var session: StoredCloudSession? = null
    private var installationPolling: Job? = null

    init {
        viewModelScope.launch { restoreSession() }
        viewModelScope.launch {
            delay(600)
            migrateLegacyCredentialIfAvailable()
        }
    }

    fun handleIntent(intent: AwwalSetupIntent) {
        when (intent) {
            is AwwalSetupIntent.StartEmail -> startEmail(intent.email)
            is AwwalSetupIntent.CompleteEmail -> completeEmail(intent.token, intent.state)
            is AwwalSetupIntent.CompleteGoogle -> completeGoogle(intent.idToken, intent.nonce)
            is AwwalSetupIntent.CreateInstallation -> createInstallation(
                intent.domain,
                intent.mode
            )
            AwwalSetupIntent.RefreshInstallation -> refreshInstallation()
            AwwalSetupIntent.ConnectGateway -> viewModelScope.launch { connectOwnedGateway() }
            AwwalSetupIntent.SignOut -> signOut()
            is AwwalSetupIntent.ShowAdvancedRecovery -> _state.update {
                it.copy(showAdvancedRecovery = intent.show, error = null)
            }
            is AwwalSetupIntent.ExternalError -> _state.update {
                it.copy(busy = false, error = intent.message)
            }
            AwwalSetupIntent.ClearError -> _state.update { it.copy(error = null) }
        }
    }

    private suspend fun restoreSession() {
        val stored = cloudSessionStore.read()
        if (stored == null) {
            _state.update { it.copy(stage = AccountSetupStage.SIGNED_OUT) }
            return
        }
        runCatching { cloud.refresh(stored.refreshToken) }
            .onSuccess { finishSession(it, attemptAutoConnect = true) }
            .onFailure {
                cloudSessionStore.clear()
                session = null
                _state.update { state -> state.copy(stage = AccountSetupStage.SIGNED_OUT) }
            }
    }

    private fun startEmail(email: String) = runBusy {
        require(email.contains('@')) { "Enter a valid email address." }
        val emailState = newEmailState()
        cloudSessionStore.savePendingEmailState(emailState)
        try {
            cloud.startEmail(email, emailState)
        } catch (error: Exception) {
            cloudSessionStore.clearPendingEmailState()
            throw error
        }
        _state.update {
            it.copy(stage = AccountSetupStage.EMAIL_SENT, busy = false, error = null)
        }
    }

    private fun completeEmail(token: String, callbackState: String) = runBusy {
        require(token.isNotBlank()) { "Magic-link token is missing." }
        val pendingState = cloudSessionStore.readPendingEmailState()
            ?: throw IllegalStateException("Request a new email sign-in link on this device.")
        require(constantTimeEquals(pendingState, callbackState)) {
            "This email sign-in link was not requested on this device."
        }
        val session = cloud.completeEmail(token, pendingState)
        finishSession(session, attemptAutoConnect = true)
    }

    private fun completeGoogle(idToken: String, nonce: String) = runBusy {
        finishSession(cloud.signInWithGoogle(idToken, nonce), attemptAutoConnect = true)
    }

    private suspend fun finishSession(
        cloudSession: CloudSessionDto,
        attemptAutoConnect: Boolean
    ) {
        cloudSessionStore.clearPendingEmailState()
        val stored = StoredCloudSession(
            accessToken = cloudSession.accessToken,
            refreshToken = cloudSession.refreshToken,
            refreshExpiresAt = cloudSession.refreshExpiresAt,
            accountId = cloudSession.account.accountId,
            email = cloudSession.account.email,
            displayName = cloudSession.account.displayName
        )
        cloudSessionStore.save(stored)
        session = stored
        _state.update {
            it.copy(
                stage = AccountSetupStage.ACCOUNT_READY,
                account = cloudSession.account,
                busy = false,
                error = null
            )
        }
        if (attemptAutoConnect) connectOwnedGateway()
    }

    private fun createInstallation(domain: String, mode: String) = runBusy {
        val current = requireSession()
        val created = cloud.createInstallation(
            current.accessToken,
            InstallationRequest(domain.trim(), mode)
        )
        _state.update {
            it.copy(
                stage = AccountSetupStage.INSTALLATION_CREATED,
                installation = created,
                busy = false,
                error = null
            )
        }
        startPolling(created.installationId)
    }

    private fun refreshInstallation() {
        val id = _state.value.installation?.installationId ?: return
        viewModelScope.launch { pollOnce(id) }
    }

    private fun startPolling(installationId: String) {
        installationPolling?.cancel()
        installationPolling = viewModelScope.launch {
            while (isActive) {
                delay(4_000)
                if (pollOnce(installationId)) return@launch
            }
        }
    }

    /** Returns true when polling reached a terminal state. */
    private suspend fun pollOnce(installationId: String): Boolean {
        val current = session ?: return true
        return try {
            val latest = cloud.installation(current.accessToken, installationId)
            val command = _state.value.installation?.command.orEmpty()
            val merged = latest.copy(command = command)
            _state.update {
                it.copy(
                    stage = when (latest.state) {
                        "hermes_ready", "paired" -> AccountSetupStage.CONNECTING
                        "failed" -> AccountSetupStage.INSTALLATION_CREATED
                        else -> AccountSetupStage.INSTALLING
                    },
                    installation = merged,
                    error = latest.errorCode.takeIf { code -> code.isNotBlank() }
                )
            }
            when (latest.state) {
                "hermes_ready", "paired" -> {
                    connectOwnedGateway()
                    true
                }
                "failed" -> true
                else -> false
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _state.update { it.copy(error = friendlyMessage(error)) }
            false
        }
    }

    private suspend fun connectOwnedGateway() {
        val current = session ?: return
        try {
            _state.update { it.copy(busy = true, stage = AccountSetupStage.CONNECTING, error = null) }
            val gateways = cloud.gateways(current.accessToken)
            val ready = gateways.firstOrNull {
                it.readiness in setOf("hermes_ready", "paired")
            }
            if (ready == null) {
                _state.update {
                    it.copy(
                        stage = if (it.installation == null) {
                            AccountSetupStage.ACCOUNT_READY
                        } else {
                            AccountSetupStage.INSTALLING
                        },
                        gateway = gateways.firstOrNull(),
                        busy = false
                    )
                }
                return
            }
            val deviceId = cloudSessionStore.deviceId()
            val label = deviceLabel()
            val grant = cloud.pairingGrant(
                current.accessToken,
                ready.gatewayId,
                PairingGrantRequest(deviceId, label)
            )
            val identity = pairing.identity(grant.gatewayUrl)
            check(identity.gatewayId == grant.gatewayId && identity.pairing) {
                "The Gateway identity did not match the account claim."
            }
            val bundle = pairing.exchange(grant.gatewayUrl, grant.grant, label)
            check(pairing.verify(bundle)) { "The new device credential could not be verified." }
            activateDeviceCredential(bundle)
            _state.update {
                it.copy(
                    stage = AccountSetupStage.PAIRED,
                    gateway = ready,
                    busy = false,
                    error = null
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _state.update {
                it.copy(
                    stage = if (it.installation == null) {
                        AccountSetupStage.ACCOUNT_READY
                    } else {
                        AccountSetupStage.INSTALLATION_CREATED
                    },
                    busy = false,
                    error = friendlyMessage(error)
                )
            }
        }
    }

    private suspend fun migrateLegacyCredentialIfAvailable() {
        val config = gatewayPreferences.connectionConfig.first()
        if (config.credentialKind == GatewayCredentialKind.DEVICE) return
        val baseUrl = config.baseUrlOverride ?: defaultGatewayUrl
        val credential = when {
            !config.apiKeyOverride.isNullOrBlank() -> config.apiKeyOverride
            config.baseUrlOverride == null -> defaultGatewayCredential
            else -> ""
        }.orEmpty()
        if (credential.isBlank()) return
        runCatching {
            val identity = pairing.identity(baseUrl)
            if (identity.gatewayId.isBlank()) return@runCatching
            val deviceId = cloudSessionStore.deviceId()
            val existingDeviceId = credential
                .takeIf { it.startsWith("awd_") }
                ?.substringAfter("awd_")
                ?.substringBefore('.')
                ?.takeIf { it.isNotBlank() }
            val bundle = if (existingDeviceId != null) {
                GatewayCredentialBundle(
                    gatewayId = identity.gatewayId,
                    gatewayUrl = GatewayUrlPolicy.normalizeBaseUrl(baseUrl)
                        ?: return@runCatching,
                    deviceId = existingDeviceId,
                    deviceToken = credential
                )
            } else {
                pairing.migrateLegacy(baseUrl, credential, deviceId, deviceLabel())
            }
            check(bundle.gatewayId == identity.gatewayId && pairing.verify(bundle))
            activateDeviceCredential(bundle)
        }
    }

    private fun signOut() {
        installationPolling?.cancel()
        viewModelScope.launch {
            session?.refreshToken?.let { refreshToken ->
                runCatching { cloud.logout(refreshToken) }
            }
            cloudSessionStore.clear()
            session = null
            _state.value = AwwalSetupState(stage = AccountSetupStage.SIGNED_OUT)
        }
    }

    private fun runBusy(block: suspend () -> Unit) {
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.update { it.copy(busy = false, error = friendlyMessage(error)) }
            }
        }
    }

    private fun newEmailState(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun constantTimeEquals(expected: String, actual: String): Boolean {
        val expectedBytes = expected.encodeToByteArray()
        val actualBytes = actual.encodeToByteArray()
        return expectedBytes.size == actualBytes.size && MessageDigest.isEqual(expectedBytes, actualBytes)
    }

    private fun requireSession(): StoredCloudSession = session
        ?: throw IllegalStateException("Sign in to Awwal before creating an installation.")

    private fun deviceLabel(): String = listOf(Build.MANUFACTURER, Build.MODEL)
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .trim()
        .ifBlank { "Awwal Android" }
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        .take(120)

    private fun friendlyMessage(error: Exception): String {
        if (error is ClientRequestException) {
            return when (error.response.status.value) {
                401 -> "Sign in again to approve this device."
                403 -> "This account is not invited to the Awwal beta."
                409 -> "The Gateway is not ready yet. Check installation status and try again."
                429 -> "Too many attempts. Wait a moment and try again."
                else -> "Awwal Cloud rejected the request (${error.response.status.value})."
            }
        }
        return error.message?.takeIf { it.isNotBlank() } ?: "Setup could not continue."
    }
}
