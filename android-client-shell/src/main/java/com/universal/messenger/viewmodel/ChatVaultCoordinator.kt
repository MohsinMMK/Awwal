package com.universal.messenger.viewmodel

import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.VaultPairingTokenDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Owns vault network operations and their projection into [ChatUiState]. */
internal interface VaultGateway {
    suspend fun listPairingTokens(): List<VaultPairingTokenDto>
    suspend fun createPairingToken(
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto
    suspend fun revokePairingToken(tokenId: String)
    suspend fun updatePairingToken(
        tokenId: String,
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto
    suspend fun regeneratePairingToken(tokenId: String): VaultPairingTokenDto
}

internal class StreamProcessorVaultGateway(
    private val streamProcessor: StreamProcessor
) : VaultGateway {
    override suspend fun listPairingTokens(): List<VaultPairingTokenDto> =
        streamProcessor.listPairingTokens()

    override suspend fun createPairingToken(
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto = streamProcessor.createPairingToken(label, agentType, capabilities)

    override suspend fun revokePairingToken(tokenId: String) {
        streamProcessor.revokePairingToken(tokenId)
    }

    override suspend fun updatePairingToken(
        tokenId: String,
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto =
        streamProcessor.updatePairingToken(tokenId, label, agentType, capabilities)

    override suspend fun regeneratePairingToken(tokenId: String): VaultPairingTokenDto =
        streamProcessor.regeneratePairingToken(tokenId)
}

internal class ChatVaultCoordinator(
    private val gateway: VaultGateway,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<ChatUiState>
) {
    fun unlock() {
        uiState.update { it.copy(vaultUnlocked = true, error = null) }
        loadPairingTokens()
    }

    fun lock() {
        uiState.update {
            it.copy(
                vaultUnlocked = false,
                vaultPairingTokens = emptyList(),
                lastGeneratedPairingToken = null
            )
        }
    }

    fun clearGeneratedToken() {
        uiState.update { it.copy(lastGeneratedPairingToken = null) }
    }

    fun loadPairingTokens() {
        scope.launch {
            runCatching { gateway.listPairingTokens() }
                .onSuccess { tokens ->
                    uiState.update { state ->
                        state.copy(vaultPairingTokens = tokens.map(VaultPairingTokenDto::toUi))
                    }
                }
                .onFailure { error ->
                    uiState.update { state ->
                        state.copy(error = "Unable to load pairing keys: ${error.message}")
                    }
                }
        }
    }

    fun generate(intent: ChatIntent.GeneratePairingToken) {
        scope.launch {
            uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val token = gateway.createPairingToken(
                    intent.label,
                    intent.agentType,
                    intent.capabilities
                )
                uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        lastGeneratedPairingToken = token.secret,
                        vaultPairingTokens = state.vaultPairingTokens + token.toUi()
                    )
                }
            } catch (error: Exception) {
                uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        error = "Unable to generate pairing key: ${error.message}"
                    )
                }
            }
        }
    }

    fun revoke(tokenId: String) {
        scope.launch {
            runCatching { gateway.revokePairingToken(tokenId) }
            uiState.update { state ->
                state.copy(vaultPairingTokens = state.vaultPairingTokens.filterNot { it.tokenId == tokenId })
            }
        }
    }

    fun update(intent: ChatIntent.UpdatePairingToken) {
        scope.launch {
            runCatching {
                gateway.updatePairingToken(
                    tokenId = intent.tokenId,
                    label = intent.label,
                    agentType = intent.agentType,
                    capabilities = intent.capabilities
                )
            }.onSuccess { token ->
                uiState.update { state ->
                    state.copy(
                        vaultPairingTokens = state.vaultPairingTokens.map {
                            if (it.tokenId == token.tokenId) token.toUi() else it
                        },
                        error = null
                    )
                }
            }.onFailure { error ->
                uiState.update { it.copy(error = "Unable to update pairing key: ${error.message}") }
            }
        }
    }

    fun regenerate(tokenId: String) {
        scope.launch {
            runCatching { gateway.regeneratePairingToken(tokenId) }
                .onSuccess { token ->
                    uiState.update { state ->
                        state.copy(
                            lastGeneratedPairingToken = token.secret,
                            vaultPairingTokens = state.vaultPairingTokens.map {
                                if (it.tokenId == token.tokenId) token.toUi() else it
                            },
                            error = null
                        )
                    }
                }
                .onFailure { error ->
                    uiState.update { it.copy(error = "Unable to regenerate pairing key: ${error.message}") }
                }
        }
    }
}

private fun VaultPairingTokenDto.toUi(): VaultPairingTokenUi = VaultPairingTokenUi(
    tokenId = tokenId,
    label = label,
    token = secret,
    agentType = agentType,
    capabilities = capabilities,
    createdAt = createdAt,
    claimedAt = claimedAt,
    revokedAt = revokedAt
)
