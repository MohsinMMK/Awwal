package com.universal.messenger.ui.theme

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * T5-F2: official [PullToRefreshBox] with the Material 3 Expressive
 * [PullToRefreshDefaults.LoadingIndicator] (contained, morphing shape). The same
 * [rememberPullToRefreshState] is passed to the box and the indicator, as the pull-to-refresh
 * guide requires for a custom indicator. Screens must also offer a visible Refresh button
 * (WCAG 2.5.7: dragging needs a single-pointer alternative).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AwwalPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullState,
        modifier = modifier,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullState,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        },
        content = content
    )
}
