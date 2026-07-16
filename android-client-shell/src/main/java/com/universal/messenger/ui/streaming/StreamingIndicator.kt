package com.universal.messenger.ui.streaming

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.DurationBasedAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.universal.messenger.ui.theme.LocalHermesTokens

@Composable
fun StreamingCursor(
    modifier: Modifier = Modifier
) {
    val motionSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
        as? DurationBasedAnimationSpec<Float>
    val alpha = if (motionSpec != null) {
        val transition = rememberInfiniteTransition(label = "streaming-cursor")
        val animatedAlpha by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = motionSpec,
                repeatMode = RepeatMode.Reverse
            ),
            label = "streaming-cursor-alpha"
        )
        animatedAlpha
    } else {
        1f
    }
    Box(
        modifier = modifier
            .width(7.dp)
            .height(18.dp)
            .alpha(alpha)
            .testTag(com.universal.messenger.ui.chat.ChatTestTags.StreamingCursor)
            .background(MaterialTheme.colorScheme.primary, LocalHermesTokens.current.radius.pillShape)
    )
}
