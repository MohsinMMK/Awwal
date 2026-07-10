package com.universal.messenger.viewmodel

import com.universal.messenger.network.VaultPairingTokenDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatVaultCoordinatorTest {
    @Test
    fun unlockLoadsPairingTokensAndLockClearsVaultState() = runTest {
        val gateway = FakeVaultGateway(
            tokens = listOf(
                VaultPairingTokenDto(
                    tokenId = "token-1",
                    label = "Hermes",
                    secret = "secret-value",
                    agentType = "hermes",
                    capabilities = listOf("chat", "tools"),
                    createdAt = 123
                )
            )
        )
        val state = MutableStateFlow(ChatUiState())
        val coordinator = ChatVaultCoordinator(
            gateway,
            CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            state
        )

        coordinator.unlock()
        advanceUntilIdle()

        assertTrue(state.value.vaultUnlocked)
        assertNull(state.value.error)
        assertEquals("token-1", state.value.vaultPairingTokens.single().tokenId)
        assertEquals("secret-value", state.value.vaultPairingTokens.single().token)

        coordinator.lock()

        assertFalse(state.value.vaultUnlocked)
        assertTrue(state.value.vaultPairingTokens.isEmpty())
        assertNull(state.value.lastGeneratedPairingToken)
    }

    @Test
    fun loadFailureKeepsVaultUnlockedAndReportsActionableError() = runTest {
        val state = MutableStateFlow(ChatUiState())
        val coordinator = ChatVaultCoordinator(
            FakeVaultGateway(loadError = IllegalStateException("gateway unavailable")),
            CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            state
        )

        coordinator.unlock()
        advanceUntilIdle()

        assertTrue(state.value.vaultUnlocked)
        assertTrue(state.value.vaultPairingTokens.isEmpty())
        assertEquals("Unable to load pairing keys: gateway unavailable", state.value.error)
    }
}

private class FakeVaultGateway(
    private val tokens: List<VaultPairingTokenDto> = emptyList(),
    private val loadError: Throwable? = null
) : VaultGateway {
    override suspend fun listPairingTokens(): List<VaultPairingTokenDto> {
        loadError?.let { throw it }
        return tokens
    }

    override suspend fun createPairingToken(
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto = unsupported()

    override suspend fun revokePairingToken(tokenId: String) = unsupported<Unit>()

    override suspend fun updatePairingToken(
        tokenId: String,
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto = unsupported()

    override suspend fun regeneratePairingToken(tokenId: String): VaultPairingTokenDto = unsupported()

    private fun <T> unsupported(): T = error("Not used by this test")
}
