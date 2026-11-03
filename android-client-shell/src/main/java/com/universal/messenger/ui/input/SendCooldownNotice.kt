package com.universal.messenger.ui.input

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.universal.messenger.R
import com.universal.messenger.model.SendCooldownUi
import com.universal.messenger.prefs.GatewayCooldown
import com.universal.messenger.ui.states.rememberArmedAnnouncement
import com.universal.messenger.viewmodel.formatCountdown
import kotlinx.coroutines.delay

internal object SendCooldownTestTags {
    const val Notice = "send_cooldown_notice"
    const val CountdownText = "send_cooldown_countdown"
}

/**
 * One supporting line under the composer while the gateway asked the client to wait.
 *
 * Accessibility (https://developer.android.com/develop/ui/compose/accessibility/semantics):
 * "Live regions shouldn't be used on content that updates frequently, such as countdown timers".
 * The ticking text is therefore cleared from semantics; the container carries a static polite
 * announcement computed once when the cooldown starts, and a single "You can send messages
 * again" announcement when it ends (shown for 3 s, then removed).
 *
 * The container is one node from cooldown start until the end notice is removed, and its text is
 * applied through [rememberArmedAnnouncement], because Compose reports live-region changes only
 * for nodes that were already on screen.
 */
@Composable
fun SendCooldownNotice(
    cooldown: SendCooldownUi?,
    modifier: Modifier = Modifier
) {
    val resources = LocalResources.current
    val secondsUnit = stringResource(R.string.duration_unit_seconds_short)
    val endText = stringResource(R.string.send_cooldown_a11y_end)
    var wasActive by remember { mutableStateOf(false) }
    var showEnded by remember { mutableStateOf(false) }
    val active = cooldown != null

    val startAnnouncement = cooldown?.let { current ->
        remember(current.reason, current.totalMillis, resources) {
            val waitText = spokenWait(resources, current.remainingMillis)
            val template = if (current.reason == GatewayCooldown.Reason.UNAVAILABLE) {
                R.string.send_cooldown_a11y_start_unavailable
            } else {
                R.string.send_cooldown_a11y_start
            }
            resources.getString(template, waitText)
        }
    }

    LaunchedEffect(active) {
        if (active) {
            wasActive = true
            showEnded = false
        } else if (wasActive) {
            showEnded = true
            wasActive = false
            delay(END_ANNOUNCEMENT_MILLIS)
            showEnded = false
        }
    }

    // `wasActive` is still true in the first composition after the cooldown ends, so the node is
    // never dropped between the start and the end announcement.
    val ending = !active && (wasActive || showEnded)
    val announcement = startAnnouncement ?: endText.takeIf { ending }
    val armedAnnouncement = rememberArmedAnnouncement(announcement)
    if (announcement == null) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag(SendCooldownTestTags.Notice)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                armedAnnouncement?.let { contentDescription = it }
            }
    ) {
        val visibleText = if (cooldown != null) {
            val wait = formatCountdown(cooldown.remainingMillis, secondsUnit)
            stringResource(
                if (cooldown.reason == GatewayCooldown.Reason.UNAVAILABLE) {
                    R.string.send_cooldown_unavailable
                } else {
                    R.string.send_cooldown_rate_limited
                },
                wait
            )
        } else {
            endText
        }
        Text(
            text = visibleText,
            style = MaterialTheme.typography.bodySmall,
            color = if (cooldown?.reason == GatewayCooldown.Reason.UNAVAILABLE) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier
                .testTag(SendCooldownTestTags.CountdownText)
                .clearAndSetSemantics { }
        )
    }
}

private const val END_ANNOUNCEMENT_MILLIS = 3_000L

private fun spokenWait(resources: android.content.res.Resources, millis: Long): String {
    val totalSeconds = ((millis.coerceAtLeast(0L) + 999) / 1_000).toInt()
    return if (totalSeconds < 60) {
        resources.getQuantityString(R.plurals.send_cooldown_a11y_seconds, totalSeconds, totalSeconds)
    } else {
        val minutes = (totalSeconds + 59) / 60
        resources.getQuantityString(R.plurals.send_cooldown_a11y_minutes, minutes, minutes)
    }
}
