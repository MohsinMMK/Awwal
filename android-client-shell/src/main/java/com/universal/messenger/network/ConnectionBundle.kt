package com.universal.messenger.network

import android.net.Uri

data class ConnectionBundle(
    val gatewayUrl: String,
    val gatewayApiKey: String = "",
    val agentId: String = "hermes",
    val setupCode: String = ""
)

object ConnectionBundleParser {
    fun parseDeepLink(uri: Uri?): ConnectionBundle? {
        if (uri == null) return null
        if (uri.scheme != "awwal" || uri.host != "connect") return null
        return parseAwwalConnectQuery(
            code = uri.getQueryParameter("code"),
            gatewayUrl = uri.getQueryParameter("gw"),
            gatewayApiKey = uri.getQueryParameter("key"),
            agentId = uri.getQueryParameter("agent")
        )
    }

    fun parsePaste(text: String): ConnectionBundle? {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return null
        return runCatching { parseDeepLink(Uri.parse(trimmed)) }.getOrNull()
            ?: parseHttpsSetupLink(trimmed)
            ?: parseAwwalConnectString(trimmed)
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
            return ConnectionBundle(
                gatewayUrl = "",
                setupCode = normalizedCode,
                agentId = agentId?.trim().orEmpty().ifBlank { "hermes" }
            )
        }
        val normalizedGateway = gatewayUrl?.trim().orEmpty()
        if (normalizedGateway.isBlank()) return null
        return ConnectionBundle(
            gatewayUrl = normalizedGateway.trimEnd('/'),
            gatewayApiKey = gatewayApiKey?.trim().orEmpty(),
            agentId = agentId?.trim().orEmpty().ifBlank { "hermes" }
        )
    }

    private fun parseHttpsSetupLink(text: String): ConnectionBundle? {
        val uri = runCatching { Uri.parse(text) }.getOrNull() ?: return null
        if (uri.scheme != "https" && uri.scheme != "http") return null
        if (!uri.path.orEmpty().startsWith("/setup")) return null
        val code = uri.getQueryParameter("code")?.trim().orEmpty()
        if (code.isBlank()) return null
        val gatewayUrl = "${uri.scheme}://${uri.host}".trimEnd('/')
        return ConnectionBundle(
            gatewayUrl = gatewayUrl,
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
}