package com.universal.messenger.network

import java.net.URI
import java.security.MessageDigest

/** A normalized gateway origin. Credentials are scoped to this exact value. */
data class GatewayOrigin(
    val scheme: String,
    val host: String,
    val port: Int?
) {
    val value: String = buildString {
        append(scheme)
        append("://")
        append(host)
        port?.let { append(":$it") }
    }
}

object GatewayConnectionIdentity {
    /** Stable identity for device credentials. Token rotation must not move local conversations. */
    fun id(gatewayId: String): String = digest("gateway\u0000${gatewayId.trim().lowercase()}")

    /** Legacy identity retained only long enough to migrate 1.0.x local data. */
    fun legacyId(baseUrl: String, apiKey: String): String {
        val normalized = GatewayUrlPolicy.normalizeBaseUrl(baseUrl).orEmpty()
        // This byte-for-byte matches the identity shipped in 1.0.x. Changing it would
        // orphan the Room rows that must be re-keyed after the master-key exchange.
        return digest("$normalized\u0000${apiKey.trim()}")
    }

    @Deprecated("Use id(gatewayId) for device credentials or legacyId for migration")
    fun id(baseUrl: String, apiKey: String): String = legacyId(baseUrl, apiKey)

    private fun digest(value: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }
}

object GatewayUrlPolicy {
    private val cleartextDevelopmentHosts = setOf("10.0.2.2", "localhost", "127.0.0.1")

    fun normalizeBaseUrl(raw: String): String? {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        if (uri.userInfo != null || uri.query != null || uri.fragment != null) return null
        if (uri.path.orEmpty().let { it.isNotEmpty() && it != "/" }) return null
        return origin(uri.scheme, uri.host, uri.port)?.value
    }

    fun isApprovedLocalDevelopmentBaseUrl(raw: String): Boolean {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return false
        return uri.scheme.equals("http", ignoreCase = true) &&
            uri.host?.lowercase()?.trimEnd('.') in cleartextDevelopmentHosts
    }

    fun origin(scheme: String?, host: String?, port: Int = -1): GatewayOrigin? {
        val normalizedScheme = scheme?.lowercase()?.takeIf { it == "https" || it == "http" }
            ?: return null
        val normalizedHost = host?.lowercase()?.trimEnd('.')?.takeIf { it.isNotBlank() }
            ?: return null
        if (normalizedScheme == "http" && normalizedHost !in cleartextDevelopmentHosts) return null
        if (port !in -1..65535 || port == 0) return null
        val defaultPort = when (normalizedScheme) {
            "https" -> 443
            else -> 80
        }
        return GatewayOrigin(
            scheme = normalizedScheme,
            host = normalizedHost,
            port = port.takeIf { it > 0 && it != defaultPort }
        )
    }
}
