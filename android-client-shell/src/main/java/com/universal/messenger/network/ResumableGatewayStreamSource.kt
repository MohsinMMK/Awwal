package com.universal.messenger.network

import android.util.Log
import com.universal.messenger.model.AgentFrame
import com.universal.messenger.model.FrameType
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.sse.sse
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.sse.ServerSentEvent
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** One parsed SSE event id in T1 form `<streamId>:<seq>`; opaque ids are kept verbatim. */
internal data class SseEventId(val raw: String, val streamId: String?, val seq: Long?) {
    companion object {
        private val PATTERN = Regex("^(str_[A-Za-z0-9_-]{22}):(\\d{1,9})$")

        /** WHATWG: set the last event id only "If the field value does not contain U+0000 NULL". */
        fun parse(raw: String?): SseEventId? = raw?.takeIf { it.isNotEmpty() && '\u0000' !in it }?.let {
            PATTERN.matchEntire(it)?.let { m -> SseEventId(it, m.groupValues[1], m.groupValues[2].toLong()) }
                ?: SseEventId(it, null, null)
        }
    }
}

/** From `Awwal-Resume-Status` on a 204, or a 400 `LAST_EVENT_ID_INVALID`. */
enum class ResumeStatus { COMPLETE, EXPIRED, GAP, UNKNOWN, INVALID }

/** Emitted by the resumable stream: frames plus connection lifecycle for the UI. */
sealed interface GatewayStreamEvent {
    data class Frame(val frame: AgentFrame, val eventId: String?) : GatewayStreamEvent
    data class Connected(
        val streamId: String?,
        val resumed: Boolean,
        /** IETF `RateLimit` items of the response (T6-F2 proactive pacing). */
        val rateLimit: List<RateLimitItem> = emptyList()
    ) : GatewayStreamEvent
    data class Reconnecting(
        val attempt: Int,
        val maxAttempts: Int,
        val delayMillis: Long,
        val reason: DropReason
    ) : GatewayStreamEvent
    data object WaitingForNetwork : GatewayStreamEvent
}

enum class DropReason { CONNECTION_CLOSED, READ_TIMEOUT, NETWORK_CHANGED, SERVER_BUSY, SERVER_UNAVAILABLE, RATE_LIMITED }

/**
 * Replay is impossible; callers reconcile from run status + history (T1 §0.1).
 *
 * [requestAlreadyHandled] is true when the very first POST (no `Last-Event-ID`) was answered
 * `204` `expired`/`gap`: T1 has already run this `clientRequestId` (tombstone, or a retained run
 * whose first frames were dropped). Resending it is pointless (same 204 until the tombstone
 * expires) and, once the tombstone is gone, would run the prompt a second time, so callers must
 * never requeue it automatically.
 */
class StreamResumeUnavailableException(
    val status: ResumeStatus,
    val lastEventId: String?,
    val requestAlreadyHandled: Boolean = false
) : java.io.IOException("Live stream could not be resumed: $status")

/** Finds a [StreamResumeUnavailableException] that says the gateway already ran this request. */
fun Throwable.isStreamRequestAlreadyHandled(): Boolean {
    var current: Throwable? = this
    var depth = 0
    while (current != null && depth < 8) {
        if (current is StreamResumeUnavailableException) return current.requestAlreadyHandled
        current = current.cause
        depth++
    }
    return false
}

internal data class StreamResumePolicy(
    val maxAttemptsPerDrop: Int = 6,
    /** Floor below a server `retry:`; a hostile `retry: 0` cannot cause a tight loop. */
    val minDelayMillis: Long = 1_000,
    val maxDelayMillis: Long = 30_000,
    /** Below the gateway's 120 s detach grace. */
    val resumeWindowMillis: Long = 110_000,
    val jitterMillis: Long = 500
)

/** One HTTP attempt. Production: [KtorSseConnector]; tests: scripted fakes. */
fun interface SseConnector {
    suspend fun connect(lastEventId: String?, sink: SseConnectionSink): SseConnectionEnd
}

interface SseConnectionSink {
    fun onOpen(status: Int, streamId: String?, resumeStatus: String?, rateLimitFieldValues: List<String> = emptyList())
    suspend fun onEvent(event: ServerSentEvent)
}

sealed interface SseConnectionEnd {
    /** `incoming` completed (normal end or an IOException Ktor treats as a server disconnect). */
    data object Closed : SseConnectionEnd
    data class NoContent(val resumeStatus: String?) : SseConnectionEnd
    data class Failed(
        val status: Int?,
        val retryAfterMillis: Long?,
        val cause: Throwable,
        /** Gateway JSON `code` of an error response (bounded read). */
        val code: String? = null
    ) : SseConnectionEnd
}

/**
 * Runs the WHATWG SSE reconnect algorithm one level above Ktor (whose built-in reconnection stays
 * off): reconnection time from `retry:`, `Last-Event-ID` when known, 204 = stop, bounded attempts
 * and window, a wait for the OS network signal, and a proactive reconnect when the default
 * network changes. Without an event id it never reconnects, because re-sending the POST could
 * submit the prompt twice (RFC 9110 §9.2.2).
 */
internal class ResumableGatewayStreamSource(
    private val connector: SseConnector,
    private val json: Json,
    private val resumeEnabled: Boolean,
    private val connectivity: ConnectivityObserver = ConnectivityObserver.AlwaysOnline,
    private val policy: StreamResumePolicy = StreamResumePolicy(),
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    private val random: Random = Random.Default
) {
    /** Duplicate frames dropped by the sequence check (debug metric). */
    @Volatile
    var duplicatesDropped: Int = 0
        private set

    fun events(): Flow<GatewayStreamEvent> = channelFlow {
        var lastEventId: SseEventId? = null
        var lastSeq = 0L
        var streamId: String? = null
        var reconnectionTimeMillis = DEFAULT_RECONNECTION_TIME_MILLIS
        var attempt = 0
        var dropStartedAt: Long? = null
        var sawRunTerminal = false

        while (true) {
            val resumedConnection = lastEventId != null
            var awaitingFirstNewFrame = resumedConnection
            var streamMismatch = false
            val sink = object : SseConnectionSink {
                override fun onOpen(status: Int, streamId: String?, resumeStatus: String?, rateLimitFieldValues: List<String>) {
                    if (status == 204) return
                    val known = lastEventId?.streamId
                    if (resumedConnection && known != null && streamId != null && streamId != known) {
                        streamMismatch = true
                    }
                    trySend(
                        GatewayStreamEvent.Connected(
                            streamId = streamId,
                            resumed = resumedConnection,
                            rateLimit = RateLimitHeader.parse(rateLimitFieldValues)
                        )
                    )
                }

                override suspend fun onEvent(event: ServerSentEvent) {
                    event.retry?.let {
                        reconnectionTimeMillis = it.coerceIn(policy.minDelayMillis, policy.maxDelayMillis)
                    }
                    if (event.data == null) return // retry-only / comment-only events are not frames
                    val id = SseEventId.parse(event.id)
                    if (id?.seq != null) {
                        val known = streamId
                        if (known != null && id.streamId != known) {
                            if (lastEventId != null) {
                                throw StreamResumeUnavailableException(ResumeStatus.UNKNOWN, lastEventId?.raw)
                            }
                        }
                        streamId = id.streamId
                        if (id.seq <= lastSeq) {
                            duplicatesDropped++
                            Log.d(TAG, "Dropped duplicate SSE frame ${id.raw}")
                            return
                        }
                    }
                    // The resume cursor moves only once the frame is delivered: a send() that is
                    // cancelled while suspended (network change, prompt cancellation) must leave
                    // Last-Event-ID on the last frame the collector actually received.
                    fun commitCursor() {
                        id?.seq?.let { lastSeq = it }
                        if (id != null) lastEventId = id
                    }
                    val frame = decodeAgentFrameEvent(json, event.event, event.data)
                    if (frame == null) {
                        commitCursor()
                        return
                    }
                    send(GatewayStreamEvent.Frame(frame, event.id))
                    commitCursor()
                    if (frame.isRunTerminal()) sawRunTerminal = true
                    if (awaitingFirstNewFrame) {
                        awaitingFirstNewFrame = false
                        attempt = 0
                        dropStartedAt = null
                    }
                }
            }

            val end: SseConnectionEnd? = connectRacingNetworkChange(lastEventId?.raw, sink) { lastEventId != null }
            if (streamMismatch) throw StreamResumeUnavailableException(ResumeStatus.UNKNOWN, lastEventId?.raw)

            var retryAfterMillis: Long? = null
            val reason: DropReason = when (end) {
                null -> DropReason.NETWORK_CHANGED
                is SseConnectionEnd.NoContent -> {
                    when (val status = resumeStatusOf(end.resumeStatus)) {
                        ResumeStatus.COMPLETE -> return@channelFlow
                        // No Last-Event-ID: T1 answered a fresh POST for a clientRequestId it
                        // already ran (gap/expired). Never resend; callers reconcile instead.
                        else -> throw StreamResumeUnavailableException(
                            status = status,
                            lastEventId = lastEventId?.raw,
                            requestAlreadyHandled = !resumedConnection
                        )
                    }
                }
                SseConnectionEnd.Closed -> {
                    if (sawRunTerminal || !resumeEnabled || lastEventId == null) return@channelFlow
                    DropReason.CONNECTION_CLOSED
                }
                is SseConnectionEnd.Failed -> {
                    val status = end.status
                    when {
                        status == 401 || status == 403 -> throw end.cause
                        status == 400 && end.code == "LAST_EVENT_ID_INVALID" ->
                            throw StreamResumeUnavailableException(ResumeStatus.INVALID, lastEventId?.raw)
                        // 422 CLIENT_REQUEST_ID_CONFLICT (and any other 422) never reconnects.
                        status == 422 -> throw end.cause
                        !resumeEnabled || lastEventId == null -> throw end.cause
                        status == 409 -> DropReason.SERVER_BUSY
                        status == 429 -> {
                            retryAfterMillis = end.retryAfterMillis
                            DropReason.RATE_LIMITED
                        }
                        status == 502 || status == 503 || status == 504 -> {
                            retryAfterMillis = end.retryAfterMillis
                            DropReason.SERVER_UNAVAILABLE
                        }
                        end.cause.hasCause { it is java.net.SocketTimeoutException || it is HttpRequestTimeoutException } ->
                            DropReason.READ_TIMEOUT
                        end.cause.hasCause { it is java.io.IOException } -> DropReason.CONNECTION_CLOSED
                        else -> throw end.cause
                    }
                }
            }

            // Reconnect step.
            val now = nowMillis()
            val dropStart = dropStartedAt ?: now.also { dropStartedAt = it }
            if (now - dropStart > policy.resumeWindowMillis) {
                throw StreamResumeUnavailableException(ResumeStatus.EXPIRED, lastEventId?.raw)
            }
            attempt++
            if (attempt > policy.maxAttemptsPerDrop) {
                throw StreamResumeUnavailableException(ResumeStatus.EXPIRED, lastEventId?.raw)
            }
            if (!connectivity.status.value.isUsable) {
                // WHATWG allows waiting for the OS to announce the network; no attempts are spent.
                send(GatewayStreamEvent.WaitingForNetwork)
                val remaining = policy.resumeWindowMillis - (nowMillis() - dropStart)
                withTimeoutOrNull(remaining.coerceAtLeast(0L)) { connectivity.status.first { it.isUsable } }
                    ?: throw StreamResumeUnavailableException(ResumeStatus.EXPIRED, lastEventId?.raw)
            }
            val delayMillis = if (reason == DropReason.NETWORK_CHANGED && attempt == 1) {
                0L
            } else {
                val backoff = (reconnectionTimeMillis shl (attempt - 1).coerceAtMost(16))
                    .coerceAtMost(policy.maxDelayMillis)
                maxOf(backoff, retryAfterMillis ?: 0L) +
                    if (policy.jitterMillis > 0) random.nextLong(0L, policy.jitterMillis) else 0L
            }
            if (nowMillis() + delayMillis - dropStart > policy.resumeWindowMillis) {
                throw StreamResumeUnavailableException(ResumeStatus.EXPIRED, lastEventId?.raw)
            }
            send(GatewayStreamEvent.Reconnecting(attempt, policy.maxAttemptsPerDrop, delayMillis, reason))
            sleep(delayMillis)
        }
    }

    /**
     * Runs one connection; returns null when a different default network appeared while connected
     * after at least one event id ("all remaining connections on the previous default network are
     * forcefully terminated", Read network state guide), so the client reconnects at once.
     */
    private suspend fun connectRacingNetworkChange(
        lastEventId: String?,
        sink: SseConnectionSink,
        hasEventId: () -> Boolean
    ): SseConnectionEnd? = coroutineScope {
        val connection = async { connector.connect(lastEventId, sink) }
        val networkChanged = async {
            connectivity.status
                .map { it.networkHandle }
                .distinctUntilChanged()
                .drop(1)
                .first { it != null && hasEventId() }
        }
        try {
            select<SseConnectionEnd?> {
                connection.onAwait { it }
                networkChanged.onAwait { null }
            }
        } finally {
            connection.cancel()
            networkChanged.cancel()
        }
    }

    private fun AgentFrame.isRunTerminal(): Boolean {
        if (type != FrameType.THOUGHT_FRAME) return false
        val payload: JsonObject = payload
        fun field(name: String) = runCatching { payload[name]?.jsonPrimitive?.contentOrNull }.getOrNull()
        if (field("code") == "STREAM_DETACHED") return true
        return field("category") == "run" && field("state") in setOf("SUCCESS", "FAILED", "CANCELLED")
    }

    companion object {
        private const val TAG = "ResumableStream"
        const val DEFAULT_RECONNECTION_TIME_MILLIS = 3_000L

        fun resumeStatusOf(header: String?): ResumeStatus = when (header?.trim()?.lowercase()) {
            "expired" -> ResumeStatus.EXPIRED
            "gap" -> ResumeStatus.GAP
            "unknown" -> ResumeStatus.UNKNOWN
            else -> ResumeStatus.COMPLETE // missing/complete: WHATWG 204 = stop
        }
    }
}

private fun Throwable.hasCause(predicate: (Throwable) -> Boolean): Boolean {
    var current: Throwable? = this
    var depth = 0
    while (current != null && depth < 8) {
        if (predicate(current)) return true
        current = current.cause
        depth++
    }
    return false
}

/** One `client.sse(...)` call per connection with `showRetryEvents = true` so `retry:` is seen. */
internal class KtorSseConnector(
    private val client: HttpClient,
    private val url: String,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val configure: HttpRequestBuilder.() -> Unit
) : SseConnector {
    override suspend fun connect(lastEventId: String?, sink: SseConnectionSink): SseConnectionEnd = try {
        var end: SseConnectionEnd = SseConnectionEnd.Closed
        client.sse(
            urlString = url,
            showRetryEvents = true,
            request = {
                configure()
                // The SSE plugin already sends `Accept: text/event-stream`.
                lastEventId?.let { header(HttpHeaders.LastEventID, it) }
            }
        ) {
            val response = call.response
            val status = response.status.value
            sink.onOpen(
                status,
                response.headers[STREAM_ID_HEADER],
                response.headers[RESUME_STATUS_HEADER],
                response.headers.getAll("RateLimit").orEmpty()
            )
            if (status == 204) {
                end = SseConnectionEnd.NoContent(response.headers[RESUME_STATUS_HEADER])
                return@sse
            }
            incoming.collect { sink.onEvent(it) }
        }
        end
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        findCause<StreamResumeUnavailableException>(error)?.let { throw it }
        val response = GatewayHttpFailure.responseOf(error)
        val status = response?.status?.value
        if (status == 204) {
            SseConnectionEnd.NoContent(response.headers[RESUME_STATUS_HEADER])
        } else {
            SseConnectionEnd.Failed(
                status = status?.takeIf { it != 200 },
                retryAfterMillis = response?.let { RetryAfter.fromResponse(it, nowMillis()) },
                cause = error,
                code = response?.takeIf { status != 200 }?.let { readCode(it) }
            )
        }
    }

    private suspend fun readCode(response: HttpResponse): String? = runCatching {
        val body = response.bodyAsText().take(4 * 1024)
        (Json.parseToJsonElement(body) as? JsonObject)?.get("code")?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    private inline fun <reified T : Throwable> findCause(error: Throwable): T? {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is T) return current
            current = current.cause
            depth++
        }
        return null
    }

    companion object {
        const val STREAM_ID_HEADER = "Awwal-Stream-Id"
        const val RESUME_STATUS_HEADER = "Awwal-Resume-Status"
    }
}
