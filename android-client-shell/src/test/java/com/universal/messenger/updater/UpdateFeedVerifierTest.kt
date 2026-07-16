package com.universal.messenger.updater

import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.time.Instant
import java.util.Base64
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateFeedVerifierTest {
    private val keyPair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()
    private val verifier = UpdateFeedVerifier(mapOf("test-key" to keyPair.public.toPem()))

    @Test
    fun verifiesExactSignedPayloadBeforeParsing() {
        val payload = payload(versionCode = 30)
        val envelope = envelope(payload)

        val verified = verifier.verify(envelope)

        assertEquals(30, verified.versionCode)
        assertEquals("1.1.4", verified.versionName)
        assertEquals(UpdateFeedVerifier.AWWAL_CERTIFICATE_SHA256, verified.apk.certificateSha256)
    }

    @Test
    fun rejectsTamperedPayloadAndUnknownKey() {
        val payload = payload()
        val signed = Json.decodeFromString<UpdateFeedEnvelope>(envelope(payload))
        val changedPayload = payload.copy(versionCode = 31, versionName = "1.1.5")
        val tampered = signed.copy(payload = Base64.getUrlEncoder().withoutPadding().encodeToString(
            JSON.encodeToString(changedPayload).encodeToByteArray()
        ))

        assertThrows(IllegalArgumentException::class.java) {
            verifier.verify(JSON.encodeToString(tampered))
        }
        assertThrows(IllegalStateException::class.java) {
            verifier.verify(JSON.encodeToString(signed.copy(keyId = "missing")))
        }
    }

    @Test
    fun rejectsUnapprovedPackageSignerAndDownloadOrigin() {
        assertThrows(IllegalArgumentException::class.java) {
            verifier.verify(envelope(payload().copy(apk = payload().apk.copy(packageName = "example.bad"))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            verifier.verify(envelope(payload().copy(apk = payload().apk.copy(certificateSha256 = "0".repeat(64)))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            verifier.verify(envelope(payload().copy(apk = payload().apk.copy(url = "https://evil.example/Awwal.apk"))))
        }
    }

    @Test
    fun rejectsMalformedVersionRolloutAndReleaseNotes() {
        assertThrows(IllegalArgumentException::class.java) {
            verifier.verify(envelope(payload().copy(versionName = "1.1")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            verifier.verify(envelope(payload().copy(rolloutSalt = "short")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            verifier.verify(envelope(payload().copy(notes = listOf("x".repeat(501)))))
        }
    }

    @Test
    fun requiredUpdateBypassesRolloutOnlyAfterRequiredTime() {
        val payload = payload(
            versionCode = 30,
            minimumSupported = 29,
            requiredAfter = "2026-08-01T00:00:00Z",
            rolloutPercent = 0
        )

        val before = UpdatePolicy.evaluate(payload, 28, "device-a", Instant.parse("2026-07-31T23:59:59Z"))
        val after = UpdatePolicy.evaluate(payload, 28, "device-a", Instant.parse("2026-08-01T00:00:00Z"))

        assertNull(before)
        assertNotNull(after)
        assertTrue(after!!.required)
    }

    @Test
    fun rolloutIsDeterministicAndHonorsBoundaries() {
        assertFalse(UpdatePolicy.isIncluded("device", "salt", 0))
        assertTrue(UpdatePolicy.isIncluded("device", "salt", 100))
        assertEquals(
            UpdatePolicy.isIncluded("device", "salt", 10),
            UpdatePolicy.isIncluded("device", "salt", 10)
        )
    }

    @Test
    fun sameOrOlderVersionsAreNeverOffered() {
        val release = payload(versionCode = 30)

        assertNull(UpdatePolicy.evaluate(release, 30, "device", Instant.parse("2026-07-16T00:00:00Z")))
        assertNull(UpdatePolicy.evaluate(release, 31, "device", Instant.parse("2026-07-16T00:00:00Z")))
    }

    @Test
    fun malformedEnvelopeIsRejected() {
        assertThrows(Exception::class.java) {
            verifier.verify("{\"schema\":1,\"keyId\":\"test-key\"}")
        }
    }

    @Test
    fun feedAndArtifactOriginsAreStrictlyAllowlisted() {
        assertTrue(UpdateFeedVerifier.isAllowedFeedUrl("https://updates.awwal.khanect.com/v1/android/stable.json"))
        assertFalse(UpdateFeedVerifier.isAllowedFeedUrl("http://updates.awwal.khanect.com/v1/android/stable.json"))
        assertFalse(UpdateFeedVerifier.isAllowedFeedUrl("https://updates.awwal.khanect.com.evil.example/v1/android/stable.json"))
        assertTrue(
            UpdateFeedVerifier.isAllowedApkUrl(
                "https://github.com/MohsinMMK/awwal-releases/releases/download/v1.1.4/AwwalAndroidClient-1.1.4.apk",
                "1.1.4"
            )
        )
    }

    private fun envelope(payload: UpdateFeedPayload): String {
        val bytes = JSON.encodeToString(payload).encodeToByteArray()
        val signature = Signature.getInstance("SHA256withECDSA").apply {
            initSign(keyPair.private)
            update(bytes)
        }.sign()
        return JSON.encodeToString(
            UpdateFeedEnvelope(
                schema = 1,
                keyId = "test-key",
                payload = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes),
                signature = Base64.getUrlEncoder().withoutPadding().encodeToString(signature)
            )
        )
    }

    private fun payload(
        versionCode: Int = 30,
        minimumSupported: Int = 1,
        requiredAfter: String? = null,
        rolloutPercent: Int = 100
    ) = UpdateFeedPayload(
        channel = "stable",
        versionCode = versionCode,
        versionName = if (versionCode == 30) "1.1.4" else "1.1.5",
        minimumSupportedVersion = minimumSupported,
        publishedAt = "2026-07-16T00:00:00Z",
        requiredAfter = requiredAfter,
        notes = listOf("Secure in-app updates"),
        rolloutPercent = rolloutPercent,
        rolloutSalt = "release-salt-2026",
        apk = UpdateApkMetadata(
            url = "https://github.com/MohsinMMK/awwal-releases/releases/download/v${if (versionCode == 30) "1.1.4" else "1.1.5"}/AwwalAndroidClient-${if (versionCode == 30) "1.1.4" else "1.1.5"}.apk",
            size = 1024,
            sha256 = "a".repeat(64),
            packageName = UpdateFeedVerifier.AWWAL_PACKAGE,
            certificateSha256 = UpdateFeedVerifier.AWWAL_CERTIFICATE_SHA256
        )
    )

    private fun java.security.PublicKey.toPem(): String {
        val encoded = Base64.getMimeEncoder(64, "\n".encodeToByteArray()).encodeToString(encoded)
        return "-----BEGIN PUBLIC KEY-----\n$encoded\n-----END PUBLIC KEY-----"
    }

    companion object {
        private val JSON = Json { encodeDefaults = true; explicitNulls = true }
    }
}
