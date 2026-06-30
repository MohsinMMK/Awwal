package com.universal.messenger.network

/**
 * Mutable gateway bearer token shared by the Ktor client and [ChatViewModel].
 */
class GatewayAuthProvider(initialApiKey: String = "") {
    @Volatile
    var apiKey: String = initialApiKey
}