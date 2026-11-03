package com.universal.messenger.model

import androidx.compose.runtime.Immutable
import com.universal.messenger.prefs.GatewayCooldown

/** Transient live-stream state while an accepted answer reconnects (T6-F1). */
@Immutable
sealed interface LiveStreamConnectionUi {
    data class Reconnecting(val attempt: Int, val maxAttempts: Int) : LiveStreamConnectionUi
    data object WaitingForNetwork : LiveStreamConnectionUi
    /** Shown for at most 2 s after the first frame of a resumed connection, then cleared. */
    data object Resumed : LiveStreamConnectionUi
}

/** Connection banner shown on Home and in Chat (T6-F3). */
@Immutable
sealed interface ConnectionBannerUi {
    data object Hidden : ConnectionBannerUi
    data object Offline : ConnectionBannerUi
    data class NoInternet(val captivePortal: Boolean) : ConnectionBannerUi
    data class GatewayUnreachable(val host: String) : ConnectionBannerUi
    data object NeedsReconnect : ConnectionBannerUi
}

/** Composer send cooldown driven by server signals (429/503 `Retry-After`, exhausted `RateLimit`). */
@Immutable
data class SendCooldownUi(
    val reason: GatewayCooldown.Reason,
    val totalMillis: Long,
    val remainingMillis: Long
) {
    val progress: Float
        get() = if (totalMillis <= 0L) 0f else (remainingMillis.toFloat() / totalMillis).coerceIn(0f, 1f)
}
