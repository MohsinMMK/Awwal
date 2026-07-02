package com.universal.messenger.prefs

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class KeystoreSecretStoreInstrumentedTest {
    @Test
    fun encryptDecryptRoundTripUsesOpaqueCiphertext() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = KeystoreSecretStore(
            context = context,
            keyAlias = "awwal_gateway_api_key_test_${System.currentTimeMillis()}"
        )
        val plaintext = "gw_test_secret_123"

        val ciphertext = store.encrypt(plaintext)
        val decrypted = store.decrypt(ciphertext)

        assertNotEquals(plaintext, ciphertext)
        assertEquals(plaintext, decrypted)
        assertEquals("", store.encrypt(""))
        assertEquals("", store.decrypt(""))
    }
}
