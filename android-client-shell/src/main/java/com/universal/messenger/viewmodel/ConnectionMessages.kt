package com.universal.messenger.viewmodel

import android.content.Context
import com.universal.messenger.R

/**
 * User-visible connection/rate-limit copy produced inside the ViewModel (which has no Context).
 * Production resolves `res/values/strings.xml` through [AndroidConnectionMessages]; [English]
 * mirrors the same resources for JVM unit tests and previews.
 */
interface ConnectionMessages {
    /** Defensive gate for sends that bypass the composer during a cooldown. */
    fun sendCooldownGate(remainingMillis: Long): String

    /** Chat send answered 429. */
    fun sendRateLimited(waitMillis: Long): String

    /** Chat send answered 503 with a wait. */
    fun sendUnavailable(waitMillis: Long): String

    /** A background GET hit a limit longer than the automatic retry window. */
    fun backgroundRateLimited(waitMillis: Long?): String

    /** T1 `422 CLIENT_REQUEST_ID_CONFLICT`: the stored message no longer matches its key. */
    fun clientRequestConflict(): String

    /** T1 `204` gap/expired on a fresh POST: the gateway already ran this message. */
    fun requestAlreadyHandled(): String

    /** T5-F2: 401/403 on a user-triggered refresh. */
    fun refreshNeedsReconnect(): String

    /** T5-F2: other 4xx on a user-triggered refresh. */
    fun refreshRejected(status: Int): String

    /** T5-F2: 5xx without a server-specified wait. */
    fun refreshServerUnavailable(status: Int): String

    /** T5-F2: network failure (no HTTP response). */
    fun refreshNoConnection(): String

    /** T5-F2: the Gateway answered, but the body could not be read (e.g. a proxy HTML page). */
    fun refreshInvalidResponse(): String

    object English : ConnectionMessages {
        override fun sendCooldownGate(remainingMillis: Long) =
            "Please wait ${formatCountdown(remainingMillis, "s")} before sending."
        override fun sendRateLimited(waitMillis: Long) =
            "Too many requests. You can send again in ${formatCountdown(waitMillis, "s")}."
        override fun sendUnavailable(waitMillis: Long) =
            "Gateway is temporarily unavailable. Try again in ${formatCountdown(waitMillis, "s")}."
        override fun backgroundRateLimited(waitMillis: Long?) = if (waitMillis == null) {
            "Too many requests. Try again shortly."
        } else {
            "Too many requests. Try again in ${formatApproximateWait(waitMillis, "s", "min")}."
        }
        override fun clientRequestConflict() = "This message changed. Send it again."
        override fun requestAlreadyHandled() =
            "Your gateway already received this message, but its reply can't be streamed. Refresh the chat to load it."
        override fun refreshNeedsReconnect() = "This phone needs to reconnect"
        override fun refreshRejected(status: Int) = "Gateway rejected the request (HTTP $status)"
        override fun refreshServerUnavailable(status: Int) = "Gateway is unavailable (HTTP $status)"
        override fun refreshNoConnection() = "No connection to the Gateway"
        override fun refreshInvalidResponse() = "Unexpected response from the Gateway"
    }
}

class AndroidConnectionMessages(context: Context) : ConnectionMessages {
    private val resources = context.applicationContext.resources
    private val secondsUnit get() = resources.getString(R.string.duration_unit_seconds_short)
    private val minutesUnit get() = resources.getString(R.string.duration_unit_minutes_short)

    override fun sendCooldownGate(remainingMillis: Long): String =
        resources.getString(R.string.send_cooldown_gate_error, formatCountdown(remainingMillis, secondsUnit))
    override fun sendRateLimited(waitMillis: Long): String =
        resources.getString(R.string.send_cooldown_rate_limited, formatCountdown(waitMillis, secondsUnit))
    override fun sendUnavailable(waitMillis: Long): String =
        resources.getString(R.string.send_cooldown_unavailable, formatCountdown(waitMillis, secondsUnit))
    override fun backgroundRateLimited(waitMillis: Long?): String = if (waitMillis == null) {
        resources.getString(R.string.background_rate_limited_unknown)
    } else {
        resources.getString(
            R.string.background_rate_limited,
            formatApproximateWait(waitMillis, secondsUnit, minutesUnit)
        )
    }
    override fun clientRequestConflict(): String = resources.getString(R.string.stream_client_request_conflict)
    override fun requestAlreadyHandled(): String = resources.getString(R.string.stream_request_already_handled)
    override fun refreshNeedsReconnect(): String = resources.getString(R.string.refresh_needs_reconnect)
    override fun refreshRejected(status: Int): String = resources.getString(R.string.refresh_rejected, status)
    override fun refreshServerUnavailable(status: Int): String =
        resources.getString(R.string.refresh_server_unavailable, status)
    override fun refreshNoConnection(): String = resources.getString(R.string.refresh_no_connection)
    override fun refreshInvalidResponse(): String = resources.getString(R.string.refresh_invalid_response)
}

/** `m:ss` at or above one minute, otherwise `N s` (rounded up so 0.4 s still reads "1 s"). */
fun formatCountdown(millis: Long, secondsUnit: String): String {
    val totalSeconds = ((millis.coerceAtLeast(0L) + 999) / 1_000)
    return if (totalSeconds >= 60) {
        "%d:%02d".format(java.util.Locale.ROOT, totalSeconds / 60, totalSeconds % 60)
    } else {
        "$totalSeconds $secondsUnit"
    }
}

/** `N s` below a minute, otherwise whole minutes rounded up (`2 min`). */
fun formatApproximateWait(millis: Long, secondsUnit: String, minutesUnit: String): String {
    val totalSeconds = ((millis.coerceAtLeast(0L) + 999) / 1_000)
    return if (totalSeconds < 60) "$totalSeconds $secondsUnit" else "${(totalSeconds + 59) / 60} $minutesUnit"
}
