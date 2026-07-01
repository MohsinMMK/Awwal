package com.universal.messenger.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun AdaptiveContentWidth(
    modifier: Modifier = Modifier,
    phoneMaxWidth: Dp = HermesAppTokens.spacing.xxl * 32,
    tabletMaxWidth: Dp = 720.dp,
    content: @Composable () -> Unit
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter
    ) {
        val maxWidth = if (maxWidth >= 600.dp) tabletMaxWidth else phoneMaxWidth
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.widthIn(max = maxWidth)
        ) {
            content()
        }
    }
}