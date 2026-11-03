package com.universal.messenger.conversations

import androidx.core.content.LocusIdCompat
import java.security.MessageDigest

/**
 * T4 stable identity of one conversation across notifications, shortcuts and the widget.
 *
 * [shortcutId] is a hash of the server-side ids, so it never changes for a conversation and is
 * never reused for another one (the Direct Share guide forbids changing a pushed shortcut's id).
 * It doubles as the notification tag and the [LocusIdCompat] value.
 */
data class ConversationKey(
    val gatewayConfigId: String,
    val agentId: String,
    val sessionId: String
) {
    init {
        require(isValidGatewayConfigId(gatewayConfigId)) { "Invalid gateway configuration id." }
        require(isValidId(agentId)) { "Invalid agent id." }
        require(isValidId(sessionId)) { "Invalid session id." }
    }

    val shortcutId: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$gatewayConfigId\u0000$agentId\u0000$sessionId".toByteArray(Charsets.UTF_8))
        "c_" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }.take(40)
    }

    val notificationTag: String get() = shortcutId

    /** Per-conversation PendingIntent request code (intents also differ by data URI). */
    val requestCode: Int get() = shortcutId.hashCode()

    fun locusId(): LocusIdCompat = LocusIdCompat(shortcutId)

    companion object {
        const val MAX_ID_LENGTH = 256
        private val GATEWAY_CONFIG_ID = Regex("[a-f0-9]{64}")

        fun isValidGatewayConfigId(value: String?): Boolean =
            value != null && GATEWAY_CONFIG_ID.matches(value)

        fun isValidId(value: String?): Boolean =
            !value.isNullOrBlank() &&
                value.length <= MAX_ID_LENGTH &&
                value.none { Character.isISOControl(it) }

        /** Returns null instead of throwing for untrusted input (intents, shortcut extras). */
        fun orNull(gatewayConfigId: String?, agentId: String?, sessionId: String?): ConversationKey? {
            if (!isValidGatewayConfigId(gatewayConfigId) || !isValidId(agentId) || !isValidId(sessionId)) {
                return null
            }
            return ConversationKey(gatewayConfigId!!, agentId!!, sessionId!!)
        }
    }
}
