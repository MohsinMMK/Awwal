package com.universal.messenger.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Mutable gateway bearer token shared by the Ktor client and [ChatViewModel].
 *
 * Backed by a [StateFlow] so credential changes are thread-safe and observable.
 * The Ktor client reads [apiKeyFlow] on each request via an interceptor installed
 * in [GatewayHttpClientFactory], avoiding stale-credential races.
 */
class GatewayAuthProvider(initialApiKey: String = "") {
    private val _apiKey = MutableStateFlow(initialApiKey)
    val apiKeyFlow: StateFlow<String> = _apiKey.asStateFlow()

    /** Current API key (thread-safe read). */
    val apiKey: String get() = _apiKey.value

    /** Update the API key (thread-safe write). */
    fun setApiKey(key: String) {
        _apiKey.value = key
    }
}
