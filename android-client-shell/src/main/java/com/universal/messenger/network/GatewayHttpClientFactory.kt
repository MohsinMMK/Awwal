package com.universal.messenger.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Builds the shared Ktor client used by [StreamProcessor].
 *
 * Uses `expectSuccess = true` so non-2xx responses throw per Ktor response validation:
 * https://ktor.io/docs/client-response-validation.html
 *
 * A per-request interceptor reads origin-bound credentials from [GatewayAuthProvider.authorizationFlow]
 * so credential changes take effect immediately without rebuilding the client.
 *
 * `HttpRequestRetry` (https://ktor.io/docs/client-request-retry.html) replays only idempotent
 * GET/HEAD calls that answered 429/503 with a short wait (RFC 9110 §9.2.2: non-idempotent
 * requests are never retried automatically). The plugin's default exception/5xx retry is removed
 * with `noRetry()` so existing candidate-URL fallback behaviour is unchanged.
 */
object GatewayHttpClientFactory {
    private const val STREAM_IDLE_TIMEOUT_SECONDS = 45L
    internal const val AUTO_RETRY_MAX_WAIT_MS = 10_000L
    internal const val AUTO_RETRY_MAX_RETRIES = 2

    fun create(
        json: Json,
        gatewayApiKey: String = "",
        gatewayBaseUrl: String = "",
        authProvider: GatewayAuthProvider? = null,
        engine: HttpClientEngine? = null,
        readTimeoutSeconds: Long? = null,
        retryDelay: (suspend (Long) -> Unit)? = null
    ): HttpClient {
        val configure: HttpClientConfig<*>.() -> Unit = {
            expectSuccess = true
            install(HttpRequestRetry) {
                noRetry()
                retryIf(maxRetries = AUTO_RETRY_MAX_RETRIES) { request, response ->
                    val idempotent = request.method == HttpMethod.Get || request.method == HttpMethod.Head
                    val status = response.status.value
                    val waitMs = RetryAfter.fromResponse(response, System.currentTimeMillis())
                    idempotent &&
                        // Setup code redemption is single-use; never replay it.
                        !request.url.encodedPath.startsWith("/api/setup/") &&
                        (status == 429 || status == 503) &&
                        (waitMs == null || waitMs <= AUTO_RETRY_MAX_WAIT_MS)
                }
                delayMillis(respectRetryAfterHeader = false) { retry ->
                    // HTTP-date aware parser instead of Ktor's seconds-only one (RFC 9110 §10.2.3).
                    val serverWait = response?.let { RetryAfter.fromResponse(it, System.currentTimeMillis()) }
                    (serverWait ?: (1_000L shl (retry - 1).coerceIn(0, 4)))
                        .coerceAtMost(AUTO_RETRY_MAX_WAIT_MS) + Random.nextLong(250)
                }
                retryDelay?.let { custom -> delay { custom(it) } }
            }
            install(HttpSend)
            install(SSE)
            install(ContentNegotiation) {
                json(json)
            }
        }
        // `HttpClient(OkHttp)` owns its engine, so closing the client also releases its threads and
        // sockets. A client given an engine instance leaves that engine open.
        val client = if (engine != null) {
            HttpClient(engine, configure)
        } else {
            HttpClient(OkHttp) {
                engine {
                    config { readTimeoutSeconds?.let { readTimeout(it, TimeUnit.SECONDS) } }
                }
                configure()
            }
        }
        val staticOrigin = GatewayUrlPolicy.normalizeBaseUrl(gatewayBaseUrl)
        client.plugin(HttpSend).intercept { request ->
            val requestUrl = request.url.build()
            val requestOrigin = GatewayUrlPolicy.origin(
                requestUrl.protocol.name,
                requestUrl.host,
                requestUrl.port
            )?.value
            val resolvedKey = authProvider?.authorizationFor(requestUrl)
                ?: gatewayApiKey.trim().takeIf {
                    it.isNotBlank() && staticOrigin != null && staticOrigin == requestOrigin
                }
            request.headers.remove(HttpHeaders.Authorization)
            if (!resolvedKey.isNullOrBlank()) {
                request.header(HttpHeaders.Authorization, "Bearer $resolvedKey")
            }
            execute(request)
        }
        return client
    }

    fun createStreaming(
        json: Json,
        gatewayApiKey: String = "",
        gatewayBaseUrl: String = "",
        authProvider: GatewayAuthProvider? = null
    ): HttpClient = create(
        json = json,
        gatewayApiKey = gatewayApiKey,
        gatewayBaseUrl = gatewayBaseUrl,
        authProvider = authProvider,
        readTimeoutSeconds = STREAM_IDLE_TIMEOUT_SECONDS
    )
}
