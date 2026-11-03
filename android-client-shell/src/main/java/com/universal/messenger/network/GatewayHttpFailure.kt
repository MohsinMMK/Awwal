package com.universal.messenger.network

import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.sse.SSEClientException
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Typed view of a failed gateway HTTP call. 429 and 503 carry the server-specified wait
 * (RFC 9110 §10.2.3 `Retry-After`, then the gateway JSON `retryAfterSeconds`, then an exhausted
 * IETF `RateLimit` item's `t`). The header always wins over the JSON body.
 */
internal sealed interface GatewayHttpFailure {
    data class RateLimited(
        val retryAfterMillis: Long?,
        val policy: String?,
        val requestId: String?
    ) : GatewayHttpFailure

    data class Unavailable(
        val retryAfterMillis: Long?,
        val code: String?,
        val requestId: String?
    ) : GatewayHttpFailure

    data class Other(val status: Int?) : GatewayHttpFailure

    companion object {
        private const val MAX_BODY_CHARS = 4 * 1024
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        /** Classifies `ResponseException` / `SSEClientException` (anywhere in the cause chain). */
        suspend fun from(error: Throwable, nowMillis: Long = System.currentTimeMillis()): GatewayHttpFailure? {
            if (error is CancellationException) return null
            val response = responseOf(error) ?: return null
            val status = response.status.value
            if (status != 429 && status != 503) return Other(status)
            val body = runCatching { response.bodyAsText().take(MAX_BODY_CHARS) }.getOrNull()
            val bodyObject = body?.let { text ->
                runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            }
            fun field(name: String): String? =
                runCatching { bodyObject?.get(name)?.jsonPrimitive?.contentOrNull }.getOrNull()
            val bodyRetryAfter = runCatching {
                bodyObject?.get("retryAfterSeconds")?.jsonPrimitive?.longOrNull
            }.getOrNull()?.takeIf { it >= 0 }?.let {
                (it * 1_000).coerceAtMost(RetryAfter.MAX_HONORED_MILLIS)
            }
            val rateLimit = RateLimitHeader.parse(response.headers.getAll("RateLimit").orEmpty())
            val wait = RetryAfter.fromResponse(response, nowMillis)
                ?: bodyRetryAfter
                ?: RateLimitHeader.cooldownMillis(null, rateLimit)
            val requestId = field("requestId")
            return if (status == 429) {
                val policy = field("policy")
                    ?: rateLimit.firstOrNull { it.remaining == 0L }?.policy
                RateLimited(wait, policy, requestId)
            } else {
                Unavailable(wait, field("code"), requestId)
            }
        }

        /** Gateway JSON `code` of the error response attached to [error] (bounded read). */
        suspend fun errorCode(error: Throwable): String? {
            val response = responseOf(error) ?: return null
            val body = runCatching { response.bodyAsText().take(MAX_BODY_CHARS) }.getOrNull() ?: return null
            return runCatching {
                (json.parseToJsonElement(body) as? JsonObject)?.get("code")?.jsonPrimitive?.contentOrNull
            }.getOrNull()
        }

        const val CLIENT_REQUEST_ID_CONFLICT = "CLIENT_REQUEST_ID_CONFLICT"

        /** HTTP response attached to [error] or one of its causes, if any. */
        fun responseOf(error: Throwable): HttpResponse? {
            var current: Throwable? = error
            var depth = 0
            while (current != null && depth < 8) {
                when (current) {
                    is ResponseException -> return current.response
                    is SSEClientException -> current.response?.let { return it }
                }
                current = current.cause
                depth++
            }
            return null
        }
    }
}
