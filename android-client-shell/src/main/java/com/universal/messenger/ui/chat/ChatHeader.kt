package com.universal.messenger.ui.chat

import androidx.compose.material3.Surface
import com.universal.messenger.ui.theme.AwwalIcons
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.universal.messenger.R
import com.universal.messenger.ui.theme.LightBackground
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.themedAgentVisualIdentityFor

internal data class ChatHeaderSurfaceStyle(
    val background: Color,
    val bottomShadowAlpha: Float,
    val bottomBlurAlpha: Float
)

internal fun chatHeaderSurfaceStyle(
    isScrolled: Boolean,
    appSurface: Color = LightBackground
): ChatHeaderSurfaceStyle = ChatHeaderSurfaceStyle(
    background = if (isScrolled) appSurface else appSurface.copy(alpha = 0f),
    bottomShadowAlpha = 0f,
    bottomBlurAlpha = 0f
)

@Composable
fun ChatHeader(
    activeAgentName: String,
    modifier: Modifier = Modifier,
    isScrolled: Boolean = false,
    agentSubtitle: String = "Connected agent",
    onBackClick: () -> Unit = {},
    onAgentClick: () -> Unit = {},
    onOverflowClick: () -> Unit = {},
    onSearchClick: (() -> Unit)? = null
) {
    val identity = themedAgentVisualIdentityFor(activeAgentName.lowercase(), activeAgentName)
    val hapticView = LocalView.current
    val containerColor by animateColorAsState(
        targetValue = if (isScrolled) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.background
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "chatTopBarColor"
    )

    TopAppBar(
        modifier = modifier,
        navigationIcon = {
            AwwalTooltip(label = "Back") {
                IconButton(
                    onClick = {
                        hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onBackClick()
                    }
                ) {
                    Icon(
                        imageVector = AwwalIcons.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            }
        },
        title = {
            Surface(
                onClick = {
                    hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onAgentClick()
                },
                shape = MaterialTheme.shapes.large,
                color = Color.Transparent
            ) {
                Row(
                    modifier = Modifier.heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(identity.container, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = identity.initials,
                            color = identity.accent,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeAgentName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = agentSubtitle.ifBlank { "Connected agent" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        actions = {
            onSearchClick?.let { openSearch ->
                val searchLabel = stringResource(R.string.search_action)
                AwwalTooltip(label = searchLabel) {
                    IconButton(
                        onClick = {
                            hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            openSearch()
                        },
                        modifier = Modifier.testTag(ChatTestTags.SearchAction)
                    ) {
                        Icon(imageVector = AwwalIcons.Search, contentDescription = searchLabel)
                    }
                }
            }
            AwwalTooltip(label = "Chat options") {
                IconButton(
                    onClick = {
                        hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onOverflowClick()
                    }
                ) {
                    Icon(
                        imageVector = AwwalIcons.MoreVert,
                        contentDescription = "Chat options"
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = containerColor,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
        )
    )
}
