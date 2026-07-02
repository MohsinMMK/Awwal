package com.universal.messenger.ui.motion

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.universal.messenger.ui.theme.LocalHermesTokens

@Composable
fun HermesTimelineMotionItem(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tokens = LocalHermesTokens.current
    val density = LocalDensity.current
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        visible = true
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(
            animationSpec = tween(
                durationMillis = tokens.motion.standard,
                easing = LinearOutSlowInEasing
            )
        ) + slideInVertically(
            initialOffsetY = { with(density) { tokens.spacing.lg.roundToPx() } },
            animationSpec = tween(
                durationMillis = tokens.motion.standard,
                easing = LinearOutSlowInEasing
            )
        ) + scaleIn(
            initialScale = 0.985f,
            animationSpec = tween(
                durationMillis = tokens.motion.quick,
                easing = LinearOutSlowInEasing
            )
        ),
        modifier = modifier
    ) {
        content()
    }
}
