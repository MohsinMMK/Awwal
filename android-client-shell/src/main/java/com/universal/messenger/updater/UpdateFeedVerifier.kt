package com.universal.messenger.updater

import java.net.URI
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.time.Instant
import java.util.Base64
import kotlinx.serialization.json.Json

class UpdateFeedVerifier(
    publicKeys: Map<String, String>,
    private val json: Json = Json { ignoreUnknownKeys = false }
) {
    private val keys: Map<String, PublicKey> = publicKeys.mapValues { (_, pem) -> decodePublicKey(pem) }

    fun verify(envelopeJson: String): UpdateFeedPayload {
        val envelope = json.decodeFromString<UpdateFeedEnvelope>(envelopeJson)
        require(envelope.schema == SUPPORTED_SCHEMA) { "Unsupported update feed schema." }
        val publicKey = keys[envelope.keyId] ?: error("Unknown update signing key.")
        val payloadBytes = decodeBase64Url(envelope.payload)
        val signatureBytes = decodeBase64Url(envelope.signature)
        val verifier = Signature.getInstance("SHA256withECDSA").apply {
            initVerify(publicKey)
            update(payloadBytes)
        }
        require(verifier.verify(signatureBytes)) { "Update feed signature is invalid." }
        return json.decodeFromString<UpdateFeedPayload>(payloadBytes.decodeToString()).also(::validatePayload)
    }

    private fun validatePayload(payload: UpdateFeedPayload) {
        require(payload.channel == "stable") { "Unsupported update channel." }
        require(payload.versionCode > 0 && payload.versionName.matches(VERSION_NAME_PATTERN)) { "Invalid update version." }
        require(payload.minimumSupportedVersion in 1..payload.versionCode) { "Invalid minimum supported version." }
        require(payload.rolloutPercent in 0..100 && payload.rolloutSalt.matches(ROLLOUT_SALT_PATTERN)) {
            "Invalid rollout policy."
        }
        require(payload.notes.size <= MAX_RELEASE_NOTES && payload.notes.all { it.length in 1..MAX_RELEASE_NOTE_LENGTH }) {
            "Invalid release notes."
        }
        require(payload.apk.packageName == AWWAL_PACKAGE) { "Update package does not match Awwal." }
        require(payload.apk.size > 0L) { "Update size is invalid." }
        require(payload.apk.sha256.isSha256() && payload.apk.certificateSha256.isSha256()) {
            "Update digest is invalid."
        }
        require(payload.apk.certificateSha256.equals(AWWAL_CERTIFICATE_SHA256, ignoreCase = true)) {
            "Update signer does not match Awwal Production."
        }
        require(isAllowedApkUrl(payload.apk.url, payload.versionName)) { "Update download URL is not allowed." }
        Instant.parse(payload.publishedAt)
        payload.requiredAfter?.let(Instant::parse)
    }

    companion object {
        const val SUPPORTED_SCHEMA = 1
        const val AWWAL_PACKAGE = "com.universal.messenger"
        const val AWWAL_CERTIFICATE_SHA256 =
            "acf3cd0d4e72ba432845face619cedebd2cb9f87ab65d02330cf60acca1abb4c"
        private val VERSION_NAME_PATTERN = Regex("[0-9]+\\.[0-9]+\\.[0-9]+")
        private val ROLLOUT_SALT_PATTERN = Regex("[A-Za-z0-9._-]{16,128}")
        private const val MAX_RELEASE_NOTES = 20
        private const val MAX_RELEASE_NOTE_LENGTH = 500

        fun isAllowedFeedUrl(url: String): Boolean = runCatching {
            val uri = URI(url)
            uri.scheme == "https" && uri.host == "updates.awwal.khanect.com" &&
                uri.path in setOf("/v1/android/stable.json", "/v1/android/test.json") &&
                uri.rawQuery == null && uri.rawFragment == null
        }.getOrDefault(false)

        fun isAllowedApkUrl(url: String, versionName: String): Boolean = runCatching {
            val uri = URI(url)
            uri.scheme == "https" && uri.host == "github.com" &&
                uri.path.startsWith("/MohsinMMK/awwal-releases/releases/download/v$versionName/") &&
                uri.path.substringAfterLast('/').let { name ->
                    name == "AwwalAndroidClient-$versionName.apk" || name == "Awwal.apk"
                } && uri.rawQuery == null && uri.rawFragment == null
        }.getOrDefault(false)

        private fun decodePublicKey(pem: String): PublicKey {
            val der = pem.lineSequence()
                .filterNot { it.startsWith("-----") }
                .joinToString("")
                .let { Base64.getDecoder().decode(it) }
            return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der))
        }

        private fun decodeBase64Url(value: String): ByteArray = Base64.getUrlDecoder().decode(value)
    }
}

object UpdatePolicy {
    fun evaluate(
        payload: UpdateFeedPayload,
        installedVersionCode: Int,
        installationId: String,
        now: Instant = Instant.now()
    ): AvailableUpdate? {
        if (payload.versionCode <= installedVersionCode) return null
        val required = installedVersionCode < payload.minimumSupportedVersion &&
            (payload.requiredAfter == null || !now.isBefore(Instant.parse(payload.requiredAfter)))
        if (!required && !isIncluded(installationId, payload.rolloutSalt, payload.rolloutPercent)) return null
        return AvailableUpdate(payload, required)
    }

    fun isIncluded(installationId: String, salt: String, percent: Int): Boolean {
        if (percent <= 0) return false
        if (percent >= 100) return true
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$salt:$installationId".encodeToByteArray())
        val bucket = (ByteBuffer.wrap(digest, 0, 4).int.toLong() and 0xffffffffL) % 100L
        return bucket < percent
    }
}

private fun String.isSha256(): Boolean = length == 64 && all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }
