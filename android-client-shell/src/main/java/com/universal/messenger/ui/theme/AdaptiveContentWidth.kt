package com.universal.messenger.ui.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Readable-width wrapper shared by every top-level and Settings sub-page.
 *
 * Horizontal safe-drawing insets (landscape display cutout, 3-button navigation bar) are applied
 * and consumed here, once, for the whole page. Without this, the page's [AwwalTopAppBar] applied
 * them again inside the already-centred column, so the title and actions drifted inward from the
 * list content below, and list content itself was never kept clear of the cutout.
 */
@Composable
fun AdaptiveContentWidth(
    modifier: Modifier = Modifier,
    phoneMaxWidth: Dp = AwwalSpacing.xxl * 32,
    tabletMaxWidth: Dp = 720.dp,
    content: @Composable () -> Unit
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.TopCenter
    ) {
        val maxWidth = if (maxWidth >= 600.dp) tabletMaxWidth else phoneMaxWidth
        Box(
            modifier = Modifier.widthIn(max = maxWidth)
        ) {
            content()
        }
    }
}
