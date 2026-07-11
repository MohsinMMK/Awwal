package com.universal.messenger.viewmodel

import com.universal.messenger.network.StreamProcessor
import com.universal.messenger.network.VaultPairingTokenDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    private var unlockGeneration: Long = 0L
    private val activeJobs = mutableSetOf<Job>()

    fun unlock() {
        unlockGeneration++
        activeJobs.toList().forEach(Job::cancel)
        activeJobs.clear()
        uiState.update { it.copy(vaultUnlocked = true, error = null) }
        loadPairingTokens()
    }

    fun lock() {
        unlockGeneration++
        activeJobs.toList().forEach(Job::cancel)
        activeJobs.clear()
        uiState.update {
            it.copy(
                vaultUnlocked = false,
                vaultPairingTokens = emptyList(),
                lastGeneratedPairingToken = null,
                isLoading = false
            )
        }
    }

    fun clearGeneratedToken() {
        uiState.update { it.copy(lastGeneratedPairingToken = null) }
    }

    fun loadPairingTokens() {
        launchUnlocked { generation ->
            try {
                val tokens = gateway.listPairingTokens()
                updateIfCurrent(generation) { state ->
                    state.copy(vaultPairingTokens = tokens.map(VaultPairingTokenDto::toUi))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateIfCurrent(generation) { state ->
                    state.copy(error = "Unable to load pairing keys: ${error.message}")
                }
            }
        }
    }

    fun generate(intent: ChatIntent.GeneratePairingToken) {
        launchUnlocked { generation ->
            updateIfCurrent(generation) { it.copy(isLoading = true, error = null) }
            try {
                val token = gateway.createPairingToken(
                    intent.label,
                    intent.agentType,
                    intent.capabilities
                )
                updateIfCurrent(generation) { state ->
                    state.copy(
                        isLoading = false,
                        lastGeneratedPairingToken = token.secret,
                        vaultPairingTokens = state.vaultPairingTokens + token.toUi()
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateIfCurrent(generation) { state ->
                    state.copy(
                        isLoading = false,
                        error = "Unable to generate pairing key: ${error.message}"
                    )
                }
            }
        }
    }

    fun revoke(tokenId: String) {
        launchUnlocked { generation ->
            try {
                gateway.revokePairingToken(tokenId)
                updateIfCurrent(generation) { state ->
                    state.copy(
                        vaultPairingTokens = state.vaultPairingTokens.filterNot { it.tokenId == tokenId },
                        error = null
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateIfCurrent(generation) {
                    it.copy(error = "Unable to revoke pairing key: ${error.message}")
                }
            }
        }
    }

    fun update(intent: ChatIntent.UpdatePairingToken) {
        launchUnlocked { generation ->
            try {
                val token = gateway.updatePairingToken(
                    tokenId = intent.tokenId,
                    label = intent.label,
                    agentType = intent.agentType,
                    capabilities = intent.capabilities
                )
                updateIfCurrent(generation) { state ->
                    state.copy(
                        vaultPairingTokens = state.vaultPairingTokens.map {
                            if (it.tokenId == token.tokenId) token.toUi() else it
                        },
                        error = null
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateIfCurrent(generation) {
                    it.copy(error = "Unable to update pairing key: ${error.message}")
                }
            }
        }
    }

    fun regenerate(tokenId: String) {
        launchUnlocked { generation ->
            try {
                val token = gateway.regeneratePairingToken(tokenId)
                updateIfCurrent(generation) { state ->
                    state.copy(
                        lastGeneratedPairingToken = token.secret,
                        vaultPairingTokens = state.vaultPairingTokens.map {
                            if (it.tokenId == token.tokenId) token.toUi() else it
                        },
                        error = null
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                updateIfCurrent(generation) {
                    it.copy(error = "Unable to regenerate pairing key: ${error.message}")
                }
            }
        }
    }

    private fun launchUnlocked(block: suspend (generation: Long) -> Unit) {
        if (!uiState.value.vaultUnlocked) return
        val generation = unlockGeneration
        val job = scope.launch { block(generation) }
        activeJobs += job
        job.invokeOnCompletion { activeJobs -= job }
    }

    private fun updateIfCurrent(
        generation: Long,
        transform: (ChatUiState) -> ChatUiState
    ) {
        uiState.update { state ->
            if (state.vaultUnlocked && generation == unlockGeneration) {
                transform(state)
            } else {
                state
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
