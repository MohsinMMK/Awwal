package com.universal.messenger.ui.settings

import androidx.annotation.StringRes
import com.universal.messenger.R
import com.universal.messenger.network.SystemBridgeDto
import com.universal.messenger.network.SystemStatusFailure
import java.time.Instant
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/*
 * T5-F5: pure presentation helpers for the system status screen (JVM-testable). User-visible copy
 * stays in strings.xml: functions return string resource ids where the text is fixed, and the
 * composables resolve them.
 */

enum class StatusLevel { Ok, Degraded, Down, Unknown }

fun overallStatusOf(status: String): StatusLevel = when (status.trim().lowercase(Locale.ROOT)) {
    "ok" -> StatusLevel.Ok
    "degraded" -> StatusLevel.Degraded
    "down" -> StatusLevel.Down
    else -> StatusLevel.Unknown
}

/** Unit words for durations; the screen passes localized resources, tests use the defaults. */
data class DurationUnits(
    val day: String = "d",
    val hour: String = "h",
    val minute: String = "m",
    val second: String = "s",
    val minuteLong: String = "min",
    val justStarted: String = "Just started"
)

/** "3 d 4 h", "5 h 12 m", "2 m 5 s", "48 s"; 0 → "Just started". */
fun formatUptime(seconds: Long, units: DurationUnits = DurationUnits()): String {
    if (seconds <= 0) return units.justStarted
    val days = seconds / 86_400
    val hours = (seconds % 86_400) / 3_600
    val minutes = (seconds % 3_600) / 60
    val secs = seconds % 60
    return when {
        days > 0 -> "$days ${units.day} $hours ${units.hour}"
        hours > 0 -> "$hours ${units.hour} $minutes ${units.minute}"
        minutes > 0 -> "$minutes ${units.minute} $secs ${units.second}"
        else -> "$secs ${units.second}"
    }
}

/** 1024-based with one decimal (".0" dropped): "512 B", "17.8 KB", "32 MB", "1.5 GB". */
fun formatBytes(bytes: Long): String {
    val value = bytes.coerceAtLeast(0)
    if (value < 1_024) return "$value B"
    val units = listOf("KB", "MB", "GB")
    var scaled = value.toDouble() / 1_024
    var index = 0
    while (scaled >= 1_024 && index < units.lastIndex) {
        scaled /= 1_024
        index++
    }
    val rounded = String.format(Locale.ROOT, "%.1f", scaled).removeSuffix(".0")
    return "$rounded ${units[index]}"
}

/** Rate-limit/stream windows: "1 h", "15 min", "90 s". */
fun formatWindow(seconds: Long, units: DurationUnits = DurationUnits()): String = when {
    seconds > 0 && seconds % 3_600 == 0L -> "${seconds / 3_600} ${units.hour}"
    seconds > 0 && seconds % 60 == 0L -> "${seconds / 60} ${units.minuteLong}"
    else -> "$seconds ${units.second}"
}

enum class BridgeHealth { Disabled, Healthy, Unhealthy, Unknown }

fun bridgeHealthOf(bridge: SystemBridgeDto): BridgeHealth = when {
    !bridge.enabled -> BridgeHealth.Disabled
    bridge.healthy == true -> BridgeHealth.Healthy
    bridge.healthy == false -> BridgeHealth.Unhealthy
    else -> BridgeHealth.Unknown
}

/** Null for no error; [R.string.system_status_bridge_error_other] takes the raw code as `%1$s`. */
@StringRes
fun bridgeErrorLabel(code: String?): Int? = when (code) {
    null, "" -> null
    "RPC_UNAVAILABLE" -> R.string.system_status_bridge_error_rpc_unavailable
    "RPC_TIMEOUT" -> R.string.system_status_bridge_error_rpc_timeout
    "UPSTREAM_UNHEALTHY" -> R.string.system_status_bridge_error_upstream_unhealthy
    "UPSTREAM_UNREACHABLE" -> R.string.system_status_bridge_error_upstream_unreachable
    "NOT_CONFIGURED" -> R.string.system_status_bridge_error_not_configured
    else -> R.string.system_status_bridge_error_other
}

/** Null means "show the raw value". */
@StringRes
fun transportLabel(transport: String): Int? = when (transport) {
    "native-rpc" -> R.string.system_status_transport_native_rpc
    "openai-compatible" -> R.string.system_status_transport_openai_compatible
    else -> null
}

/** `ip` → "per IP", `principal` → "per device", other → [R.string.system_status_partition_other] with the raw value. */
@StringRes
fun partitionLabel(partition: String): Int = when (partition) {
    "ip" -> R.string.system_status_partition_ip
    "principal" -> R.string.system_status_partition_principal
    else -> R.string.system_status_partition_other
}

/** "type" capitalised: "hermes" → "Hermes", "openclaw" → "OpenClaw". */
fun bridgeTypeLabel(type: String): String = when (type.lowercase(Locale.ROOT)) {
    "openclaw" -> "OpenClaw"
    else -> type.replaceFirstChar { it.titlecase(Locale.ROOT) }
}

/** Mirrors the audit-detail redaction list in SettingsScreen (keys containing these are skipped). */
internal val sensitiveMetricTerms = listOf(
    "key", "token", "secret", "password", "credential", "authorization", "cookie",
    "setupcode", "setup_code", "pairingcode", "pairing_code", "claimcode", "claim_code"
)

/** "redactedMessages" → "Redacted messages". */
fun humanizeMetricKey(key: String): String {
    val spaced = key.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").replace('_', ' ').replace('-', ' ')
    return spaced.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
}

/** Top-level numeric metrics only (nested objects and sensitive keys skipped), at most [max]. */
fun pluginMetricLines(metrics: JsonObject?, max: Int = 4): List<String> {
    if (metrics == null) return emptyList()
    return metrics.entries
        .asSequence()
        .filter { (key, _) -> sensitiveMetricTerms.none { key.lowercase(Locale.ROOT).contains(it) } }
        .mapNotNull { (key, value) ->
            val primitive = value as? JsonPrimitive ?: return@mapNotNull null
            if (primitive.isString) return@mapNotNull null
            val number = primitive.longOrNull?.toString()
                ?: primitive.doubleOrNull?.let { String.format(Locale.ROOT, "%.1f", it) }
                ?: return@mapNotNull null
            "${humanizeMetricKey(key)}: $number"
        }
        .take(max)
        .toList()
}

/** Epoch millis of an ISO-8601 instant, or null when blank/invalid (the time is then hidden). */
fun parseInstantMillis(isoInstant: String?): Long? =
    isoInstant?.takeIf { it.isNotBlank() }?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

/** Elapsed milliseconds from [isoInstant] to [now], or null when unparseable. */
fun relativeTime(isoInstant: String?, now: Long): Long? =
    parseInstantMillis(isoInstant)?.let { (now - it).coerceAtLeast(0) }

enum class FailureAction { Retry, Reconnect }

/** Copy for the error states. [waitSeconds] is the remaining server-requested wait, if any. */
data class FailureCopy(
    @param:StringRes val title: Int,
    @param:StringRes val body: Int?,
    val action: FailureAction,
    val waitSeconds: Long?,
    val retryEnabled: Boolean
)

fun failureMessage(failure: SystemStatusFailure, now: Long, retryNotBefore: Long?): FailureCopy {
    val remaining = retryNotBefore?.let { ((it - now).coerceAtLeast(0) + 999) / 1_000 }?.takeIf { it > 0 }
    return when (failure) {
        SystemStatusFailure.NotSupported -> FailureCopy(
            R.string.system_status_error_not_supported,
            R.string.system_status_error_not_supported_body,
            FailureAction.Retry, null, true
        )
        SystemStatusFailure.Unauthenticated -> FailureCopy(
            R.string.system_status_error_unauthenticated,
            R.string.system_status_error_unauthenticated_body,
            FailureAction.Reconnect, null, true
        )
        SystemStatusFailure.Forbidden -> FailureCopy(
            R.string.system_status_error_forbidden,
            R.string.system_status_error_forbidden_body,
            FailureAction.Retry, null, true
        )
        is SystemStatusFailure.RateLimited -> FailureCopy(
            if (remaining != null) R.string.system_status_error_rate_limited_wait else R.string.system_status_error_rate_limited,
            null,
            FailureAction.Retry, remaining, remaining == null
        )
        is SystemStatusFailure.Unavailable -> FailureCopy(
            if (remaining != null) R.string.system_status_error_unavailable_wait else R.string.system_status_error_unavailable,
            null,
            FailureAction.Retry, remaining, remaining == null
        )
        SystemStatusFailure.Offline -> FailureCopy(
            R.string.system_status_error_offline, null, FailureAction.Retry, null, true
        )
        SystemStatusFailure.InvalidResponse -> FailureCopy(
            R.string.system_status_error_invalid, null, FailureAction.Retry, null, true
        )
    }
}
