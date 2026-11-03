package com.universal.messenger.model

import androidx.compose.runtime.Immutable
import com.universal.messenger.prefs.GatewayCooldown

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
