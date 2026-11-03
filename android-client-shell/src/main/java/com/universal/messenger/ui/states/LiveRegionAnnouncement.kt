package com.universal.messenger.ui.states

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * How long a live-region node must be laid out before it receives its announcement text.
 *
 * Compose's accessibility delegate (`sendSemanticsPropertyChangeEvents` in
 * AndroidComposeViewAccessibilityDelegateCompat) reports a property change only for semantics
 * nodes that already existed in its previous snapshot, refreshed about every 100 ms, and
 * `forEachUncoveredSemanticsNode` leaves out nodes with empty bounds. A live region that is created
 * together with its text (or that is still collapsed to zero height) therefore only produces a
 * subtree change on its non-live parent and is not announced. The text is applied once the node
 * has been on screen for this long, so the change is reported on the live node itself.
 */
internal const val LIVE_REGION_ARM_DELAY_MILLIS = 500L

/**
 * Returns [announcement] once it has been stable for [LIVE_REGION_ARM_DELAY_MILLIS], or null.
 * Put the result in the `contentDescription` of a node that stays in composition with a
 * `liveRegion`, so each change of the text is a property change TalkBack announces.
 */
@Composable
internal fun rememberArmedAnnouncement(announcement: String?): String? {
    var armed by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(announcement) {
        if (announcement == null) {
            armed = null
        } else {
            delay(LIVE_REGION_ARM_DELAY_MILLIS)
            armed = announcement
        }
    }
    return armed
}
