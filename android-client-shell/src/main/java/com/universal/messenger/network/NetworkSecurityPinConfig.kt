package com.universal.messenger.network

/**
 * Builds Network Security Configuration XML for certificate pinning.
 *
 * @see <a href="https://developer.android.com/privacy-and-security/security-config">Network security configuration</a>
 */
object NetworkSecurityPinConfig {
    /**
     * Let's Encrypt ISRG Root X1 SPKI pin — recommended backup when pinning leaf/intermediate certs.
     */
    const val LETS_ENCRYPT_ISRG_ROOT_X1_PIN = "C5+lpZ7tcVwmwQIMcRtPjsQtLWUGXQrzpeacP8+CBkc="

    fun resolvedPins(primaryPins: List<String>): List<String> {
        val cleaned = primaryPins.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return emptyList()
        return if (cleaned.contains(LETS_ENCRYPT_ISRG_ROOT_X1_PIN)) {
            cleaned
        } else {
            cleaned + LETS_ENCRYPT_ISRG_ROOT_X1_PIN
        }
    }

    fun httpsOnlyXml(): String = """
        <?xml version="1.0" encoding="utf-8"?>
        <network-security-config>
            <base-config cleartextTrafficPermitted="false" />
        </network-security-config>
    """.trimIndent()

    fun pinnedDomainXml(
        domain: String,
        primaryPins: List<String>,
        pinExpiration: String
    ): String {
        val pins = resolvedPins(primaryPins)
        if (pins.isEmpty() || domain.isBlank()) {
            return httpsOnlyXml()
        }
        val pinElements = pins.joinToString(separator = "\n            ") { pin ->
            """<pin digest="SHA-256">$pin</pin>"""
        }
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <!-- Generated pin-set per Android Network Security Configuration -->
            <network-security-config>
                <base-config cleartextTrafficPermitted="false" />
                <domain-config cleartextTrafficPermitted="false">
                    <domain includeSubdomains="true">$domain</domain>
                    <pin-set expiration="$pinExpiration">
                        $pinElements
                    </pin-set>
                    <trust-anchors>
                        <certificates src="system" />
                    </trust-anchors>
                </domain-config>
            </network-security-config>
        """.trimIndent()
    }

    fun hostFromGatewayUrl(gatewayUrl: String): String {
        val withoutScheme = gatewayUrl.removePrefix("https://").removePrefix("http://")
        return withoutScheme.substringBefore('/').substringBefore(':').trim()
    }
}