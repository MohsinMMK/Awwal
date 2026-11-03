package com.universal.messenger.network

import java.security.MessageDigest

/**
 * Wire form of the persisted per-message `clientRequestId` (gateway idempotency key, T1 §0.1:
 * `^[A-Za-z0-9._:-]{8,128}$`). Deterministic, so every retry of one message carries the same key.
 */
object ClientRequestIds {
    private val WIRE = Regex("^[A-Za-z0-9._:-]{8,128}$")

    fun forWire(raw: String?): String? = raw?.trim()?.takeIf { it.isNotEmpty() }?.let {
        if (WIRE.matches(it)) it else "cr_" + sha256Hex(it).take(40)
    }

    private fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
