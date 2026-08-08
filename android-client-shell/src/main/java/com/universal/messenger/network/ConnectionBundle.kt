package com.universal.messenger.network

import android.net.Uri
import androidx.core.net.toUri
import java.net.URI

data class ConnectionBundle(
    val gatewayUrl: String,
    val gatewayApiKey: String = "",
    val agentId: String = "hermes",
    val setupCode: String = ""
)

object ConnectionBundleParser {
    fun parseExternalIntent(uri: Uri?): ConnectionBundle? {
        return uri?.toString()?.let(::parseExternalLink)
    }

    internal fun parseExternalLink(text: String): ConnectionBundle? {
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        return when {
            uri.scheme.equals("awwal", ignoreCase = true) && uri.host == "connect" -> parseAwwalConnectQuery(
                code = queryParam(uri.rawQuery.orEmpty(), "code"),
                gatewayUrl = queryParam(uri.rawQuery.orEmpty(), "gw"),
                gatewayApiKey = queryParam(uri.rawQuery.orEmpty(), "key"),
                agentId = queryParam(uri.rawQuery.orEmpty(), "agent")
            )
            uri.scheme == "https" &&
                uri.host == TRUSTED_SETUP_HOST &&
                uri.path == TRUSTED_SETUP_PATH ->
                parseHttpsSetupLink(text)
            else -> null
        }
    }

    fun parsePaste(text: String): ConnectionBundle? {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.matches(Regex("[A-Za-z0-9_-]{6,128}"))) {
            return ConnectionBundle(gatewayUrl = "", setupCode = trimmed)
        }
        return runCatching { parseManualLink(trimmed.toUri()) }.getOrNull()
            ?: parseHttpsSetupLink(trimmed)
            ?: parseAwwalConnectString(trimmed)
    }

    private fun parseManualLink(uri: Uri?): ConnectionBundle? {
        if (uri == null) return null
        return when {
            uri.scheme == "awwal" && uri.host == "connect" -> parseAwwalConnectQuery(
                code = uri.getQueryParameter("code"),
                gatewayUrl = uri.getQueryParameter("gw"),
                gatewayApiKey = uri.getQueryParameter("key"),
                agentId = uri.getQueryParameter("agent")
            )
            uri.scheme in setOf("https", "http") -> parseHttpsSetupLink(uri.toString())
            else -> null
        }
    }

    internal fun parseAwwalConnectString(raw: String): ConnectionBundle? {
        if (!raw.startsWith("awwal://connect", ignoreCase = true)) return null
        val query = raw.substringAfter('?', "")
        return parseAwwalConnectQuery(
            code = queryParam(query, "code"),
            gatewayUrl = queryParam(query, "gw"),
            gatewayApiKey = queryParam(query, "key"),
            agentId = queryParam(query, "agent")
        )
    }

    internal fun parseAwwalConnectQuery(
        code: String?,
        gatewayUrl: String?,
        gatewayApiKey: String?,
        agentId: String?
    ): ConnectionBundle? {
        val normalizedCode = code?.trim().orEmpty()
        if (normalizedCode.isNotBlank()) {
            // Custom-scheme intents are not verified app links. Keep them code-only so
            // another app cannot nominate a credential destination.
            if (!gatewayUrl.isNullOrBlank() || !gatewayApiKey.isNullOrBlank()) return null
            return ConnectionBundle(
                gatewayUrl = "",
                setupCode = normalizedCode,
                agentId = agentId?.trim().orEmpty().ifBlank { "hermes" }
            )
        }
        return null
    }

    private fun parseHttpsSetupLink(text: String): ConnectionBundle? {
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        if (uri.scheme != "https" && uri.scheme != "http") return null
        if (!uri.path.orEmpty().startsWith("/setup")) return null
        val code = queryParam(uri.rawQuery.orEmpty(), "code")?.trim().orEmpty()
        if (code.isBlank()) return null
        val authority = uri.rawAuthority ?: return null
        val gatewayUrl = "${uri.scheme}://$authority".trimEnd('/')
        val normalizedGatewayUrl = GatewayUrlPolicy.normalizeBaseUrl(gatewayUrl) ?: return null
        return ConnectionBundle(
            gatewayUrl = normalizedGatewayUrl,
            setupCode = code
        )
    }

    private fun queryParam(query: String, name: String): String? {
        return query.split('&')
            .map { part -> part.split('=', limit = 2) }
            .firstOrNull { it.firstOrNull() == name }
            ?.getOrNull(1)
            ?.let { java.net.URLDecoder.decode(it, Charsets.UTF_8.name()) }
    }

    private const val TRUSTED_SETUP_HOST = "awwal.khanect.com"
    private const val TRUSTED_SETUP_PATH = "/setup"
}
