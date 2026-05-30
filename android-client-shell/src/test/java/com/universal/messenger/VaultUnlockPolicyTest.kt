package com.universal.messenger

import androidx.biometric.BiometricManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultUnlockPolicyTest {
    @Test
    fun bypassesPromptWhenNoCredentialIsEnrolled() {
        assertTrue(shouldBypassVaultPrompt(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED))
    }

    @Test
    fun keepsPromptWhenAuthenticationIsAvailable() {
        assertFalse(shouldBypassVaultPrompt(BiometricManager.BIOMETRIC_SUCCESS))
    }
}
