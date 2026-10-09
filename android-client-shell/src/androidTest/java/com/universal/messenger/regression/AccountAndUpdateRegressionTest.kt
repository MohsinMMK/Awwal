package com.universal.messenger.regression

import android.content.Context
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.attachments.buildInputAttachment
import com.universal.messenger.prefs.GatewayCredentialKind
import com.universal.messenger.prefs.GatewayPreferences
import com.universal.messenger.updater.readAwwalPackageArchive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccountAndUpdateRegressionTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Suppress("DEPRECATION")
    @Test
    fun signatureMetadataIsPopulatedForEachSupportedPackageManagerOverload() {
        val archive = context.applicationInfo.sourceDir
        for (sdk in listOf(26, 27, 28, 32, 33)) {
            val info = requireNotNull(readAwwalPackageArchive(context.packageManager, archive, sdk))
            assertEquals(context.packageName, info.packageName)
            val signers = if (sdk >= 28) info.signingInfo?.apkContentsSigners else info.signatures
            assertEquals("Signer missing for SDK branch $sdk", 1, signers?.size)
        }
    }

    @Test
    fun changingGatewayOriginDropsDeviceCredentialAndIdentity() = runBlocking {
        val preferences = GatewayPreferences(context)
        val original = preferences.connectionConfig.first()
        try {
            preferences.setDeviceCredentialsOverride("https://paired.test", "old-gateway", "old-device", "test-device-token")
            assertEquals("test-device-token", preferences.connectionConfig.first().apiKeyOverride)
            preferences.setGatewayBaseUrlOverride("http://localhost:3000")
            val changed = preferences.connectionConfig.first()
            assertEquals("http://localhost:3000", changed.baseUrlOverride)
            assertNull(changed.apiKeyOverride)
            assertNull(changed.gatewayId)
            assertNull(changed.deviceId)
            assertEquals(GatewayCredentialKind.LEGACY_OPERATOR, changed.credentialKind)
        } finally {
            preferences.restoreConnectionConfig(original)
        }
    }

    @Test
    fun deniedAttachmentMetadataFailsWithoutCrashing() {
        val testPackage = InstrumentationRegistry.getInstrumentation().context.packageName
        val deniedUri = Uri.parse("content://$testPackage.denied-metadata/shared.pdf")
        assertNull(buildInputAttachment(context, deniedUri))
    }
}
