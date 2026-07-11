package com.universal.messenger.viewmodel

import com.universal.messenger.network.VaultPairingTokenDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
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

    @Test
    fun lockingWhileLoadIsInFlightCannotRepopulateVault() = runTest {
        val loadGate = CompletableDeferred<Unit>()
        val gateway = FakeVaultGateway(
            tokens = listOf(testToken()),
            loadGate = loadGate
        )
        val state = MutableStateFlow(ChatUiState())
        val coordinator = ChatVaultCoordinator(
            gateway,
            CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            state
        )

        coordinator.unlock()
        coordinator.lock()
        loadGate.complete(Unit)
        advanceUntilIdle()

        assertFalse(state.value.vaultUnlocked)
        assertTrue(state.value.vaultPairingTokens.isEmpty())
        assertNull(state.value.lastGeneratedPairingToken)
    }

    @Test
    fun failedServerRevocationKeepsTokenVisible() = runTest {
        val gateway = FakeVaultGateway(
            tokens = listOf(testToken()),
            revokeError = IllegalStateException("server rejected revoke")
        )
        val state = MutableStateFlow(ChatUiState())
        val coordinator = ChatVaultCoordinator(
            gateway,
            CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            state
        )
        coordinator.unlock()
        advanceUntilIdle()

        coordinator.revoke("token-1")
        advanceUntilIdle()

        assertEquals(listOf("token-1"), state.value.vaultPairingTokens.map { it.tokenId })
        assertTrue(state.value.error.orEmpty().contains("server rejected revoke"))
    }

    private fun testToken() = VaultPairingTokenDto(
        tokenId = "token-1",
        label = "Hermes",
        secret = "secret-value",
        agentType = "hermes",
        capabilities = listOf("chat"),
        createdAt = 123
    )
}

private class FakeVaultGateway(
    private val tokens: List<VaultPairingTokenDto> = emptyList(),
    private val loadError: Throwable? = null,
    private val loadGate: CompletableDeferred<Unit>? = null,
    private val revokeError: Throwable? = null
) : VaultGateway {
    override suspend fun listPairingTokens(): List<VaultPairingTokenDto> {
        loadGate?.await()
        loadError?.let { throw it }
        return tokens
    }

    override suspend fun createPairingToken(
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto = unsupported()

    override suspend fun revokePairingToken(tokenId: String) {
        revokeError?.let { throw it }
    }

    override suspend fun updatePairingToken(
        tokenId: String,
        label: String,
        agentType: String,
        capabilities: List<String>
    ): VaultPairingTokenDto = unsupported()

    override suspend fun regeneratePairingToken(tokenId: String): VaultPairingTokenDto = unsupported()

    private fun <T> unsupported(): T = error("Not used by this test")
}
