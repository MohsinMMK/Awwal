package com.universal.messenger.ui.states

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.universal.messenger.R
import com.universal.messenger.model.ConnectionBannerUi
import com.universal.messenger.ui.theme.AwwalIcons

object ConnectionBannerTestTags {
    const val Banner = "connection_status_banner"
}

/**
 * Persistent connection banner (Home and Chat). Material 3 Compose 1.5.0-beta02 has no `Banner`
 * composable, so it is composed from official `Surface` + content-slot `ListItem` + `TextButton`.
 * Persistent state uses an inline surface rather than a snackbar, which "appear temporarily".
 *
 * Hidden collapses to zero height.
 *
 * Accessibility: the Surface is the polite live region and carries "headline. detail" as its
 * content description (its texts are cleared so TalkBack does not read them twice; the action
 * button stays its own focus stop). The description is applied through
 * [rememberArmedAnnouncement] because Compose reports a live-region change only for a node that
 * was already on screen: the Surface persists while the banner moves between visible states, so
 * every change, including the first appearance, is announced once.
 */
@Composable
fun ConnectionStatusBanner(
    state: ConnectionBannerUi,
    onRetry: () -> Unit,
    onReconnect: () -> Unit,
    modifier: Modifier = Modifier,
    /** Space around the visible banner; it collapses with the banner when Hidden. */
    contentPadding: PaddingValues = PaddingValues()
) {
    var lastShown by remember { mutableStateOf<ConnectionBannerUi>(ConnectionBannerUi.Hidden) }
    SideEffect { if (state != ConnectionBannerUi.Hidden) lastShown = state }
    val content = if (state != ConnectionBannerUi.Hidden) state else lastShown
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = state != ConnectionBannerUi.Hidden,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.defaultEffectsSpec()),
        modifier = modifier
    ) {
        if (content != ConnectionBannerUi.Hidden) {
            Box(modifier = Modifier.padding(contentPadding)) {
                ConnectionBannerSurface(content, onRetry, onReconnect)
            }
        }
    }
}

private data class BannerSpec(
    val icon: ImageVector,
    val headline: String,
    val detail: String,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
    val error: Boolean
)

@Composable
private fun ConnectionBannerSurface(
    state: ConnectionBannerUi,
    onRetry: () -> Unit,
    onReconnect: () -> Unit
) {
    val spec = when (state) {
        ConnectionBannerUi.Offline -> BannerSpec(
            AwwalIcons.WifiOff,
            stringResource(R.string.conn_offline_title),
            stringResource(R.string.conn_offline_detail),
            null, null, error = false
        )
        is ConnectionBannerUi.NoInternet -> if (state.captivePortal) {
            BannerSpec(
                AwwalIcons.SignalWifiBad,
                stringResource(R.string.conn_captive_title),
                stringResource(R.string.conn_captive_detail),
                null, null, error = false
            )
        } else {
            BannerSpec(
                AwwalIcons.SignalWifiBad,
                stringResource(R.string.conn_no_internet_title),
                stringResource(R.string.conn_no_internet_detail),
                null, null, error = false
            )
        }
        is ConnectionBannerUi.GatewayUnreachable -> BannerSpec(
            AwwalIcons.CloudOff,
            stringResource(R.string.conn_gateway_unreachable_title),
            stringResource(R.string.conn_gateway_unreachable_detail, state.host),
            stringResource(R.string.conn_action_retry), onRetry, error = true
        )
        ConnectionBannerUi.NeedsReconnect -> BannerSpec(
            AwwalIcons.Key,
            stringResource(R.string.conn_needs_reconnect_title),
            stringResource(R.string.conn_needs_reconnect_detail),
            stringResource(R.string.conn_action_reconnect), onReconnect, error = true
        )
        ConnectionBannerUi.Hidden -> return
    }
    val container = if (spec.error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val onContainer = if (spec.error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    val announcement = rememberArmedAnnouncement(
        stringResource(R.string.conn_banner_a11y, spec.headline, spec.detail)
    )
    Surface(
        shape = MaterialTheme.shapes.large,
        color = container,
        contentColor = onContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ConnectionBannerTestTags.Banner)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                announcement?.let { contentDescription = it }
            }
    ) {
        ListItem(
            leadingContent = { Icon(spec.icon, contentDescription = null) },
            supportingContent = { Text(spec.detail, modifier = Modifier.clearAndSetSemantics { }) },
            trailingContent = if (spec.actionLabel != null && spec.onAction != null) {
                {
                    TextButton(
                        onClick = spec.onAction,
                        colors = ButtonDefaults.textButtonColors(contentColor = onContainer)
                    ) { Text(spec.actionLabel) }
                }
            } else {
                null
            },
            colors = ListItemDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = onContainer,
                leadingContentColor = onContainer,
                trailingContentColor = onContainer,
                supportingContentColor = onContainer
            )
        ) {
            Text(spec.headline, modifier = Modifier.clearAndSetSemantics { })
        }
    }
}
