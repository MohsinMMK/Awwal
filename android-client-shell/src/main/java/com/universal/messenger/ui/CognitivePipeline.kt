package com.universal.messenger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.ui.theme.HermesConnectorPill
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.QuietWarning
import com.universal.messenger.ui.theme.SlateSurfaceRaised

internal fun thoughtA11yDescription(thought: ThoughtFramePayload): String {
    val activity = thought.activity.ifBlank { "Agent activity" }
    val state = when (thought.state) {
        "RUNNING" -> "running"
        "SUCCESS" -> "complete"
        "FAILED" -> "failed"
        "WAITING_APPROVAL" -> "waiting for approval"
        "CANCELLED" -> "cancelled"
        else -> thought.state.lowercase().ifBlank { "updated" }
    }
    return "$activity, $state"
}

@Composable
fun CognitivePipeline(
    thoughts: List<ThoughtFramePayload>,
    modifier: Modifier = Modifier,
    displayMode: ThoughtDisplayMode = ThoughtDisplayMode.LivePipeline
) {
    if (thoughts.isEmpty() || displayMode == ThoughtDisplayMode.Hidden) return

    when (displayMode) {
        ThoughtDisplayMode.Hidden -> Unit
        ThoughtDisplayMode.CollapsedLogs -> CollapsedActivityLogs(thoughts = thoughts, modifier = modifier)
        ThoughtDisplayMode.LivePipeline -> LivePipelineCard(thoughts = thoughts, modifier = modifier)
        ThoughtDisplayMode.FullTimeline -> FullActivityTimeline(thoughts = thoughts, modifier = modifier)
    }
}

@Composable
private fun CollapsedActivityLogs(
    thoughts: List<ThoughtFramePayload>,
    modifier: Modifier = Modifier
) {
    val latestThought = thoughts.last()
    PipelineSurface(
        latestThought = latestThought,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActivityTitle(thought = latestThought)
            Text(
                text = "${thoughts.size} log${if (thoughts.size == 1) "" else "s"}",
                color = SlateTextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = "Details hidden. Switch modes to inspect activity logs.",
            color = SlateTextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun LivePipelineCard(
    thoughts: List<ThoughtFramePayload>,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    val latestThought = thoughts.last()

    PipelineSurface(
        latestThought = latestThought,
        modifier = modifier.clickable { isExpanded = !isExpanded }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ActivityTitle(thought = latestThought)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CategoryChip(category = latestThought.category)
                ConnectorChip(connector = latestThought.connector)
                androidx.compose.material3.Icon(
                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = "Toggle activity details",
                    tint = SlateTextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        AnimatedVisibility(visible = isExpanded) {
            Column(
                modifier = Modifier
                    .padding(top = 12.dp, start = 4.dp)
                    .fillMaxWidth()
            ) {
                HorizontalDivider(color = SlateBorder, thickness = 1.dp, modifier = Modifier.padding(bottom = 12.dp))
                thoughts.takeLast(3).forEachIndexed { index, thought ->
                    ActivityTimelineRow(
                        thought = thought,
                        showConnectorLine = index < thoughts.takeLast(3).lastIndex
                    )
                }
            }
        }
    }
}

@Composable
private fun FullActivityTimeline(
    thoughts: List<ThoughtFramePayload>,
    modifier: Modifier = Modifier
) {
    val latestThought = thoughts.last()
    PipelineSurface(
        latestThought = latestThought,
        modifier = modifier
    ) {
        Text(
            text = "Chronological activity logs",
            color = SlateTextSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(bottom = 12.dp)
        )
        thoughts.forEachIndexed { index, thought ->
            ActivityTimelineRow(
                thought = thought,
                showConnectorLine = index < thoughts.lastIndex
            )
        }
    }
}

@Composable
private fun PipelineSurface(
    latestThought: ThoughtFramePayload,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val borderPulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .semantics {
                stateDescription = thoughtA11yDescription(latestThought)
                if (latestThought.state == "RUNNING") {
                    liveRegion = LiveRegionMode.Polite
                }
            }
            .drawWithContent {
                drawContent()
                if (latestThought.state == "RUNNING") {
                    drawRect(
                        color = SlateTextSecondary.copy(alpha = borderPulseAlpha),
                        style = Stroke(width = 1.dp.toPx())
                    )
            }
        },
        color = LocalHermesTokens.current.surfaces.panel,
        shape = LocalHermesTokens.current.radius.largeShape,
        border = if (latestThought.state != "RUNNING") BorderStroke(1.dp, SlateBorder) else null
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun ActivityTitle(thought: ThoughtFramePayload) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ActivityStatusIndicator(state = thought.state)
        Text(
            text = thought.activity.uppercase(),
            color = SlateTextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            letterSpacing = 1.sp
        )
    }
}

@Composable
private fun ActivityStatusIndicator(state: String) {
    if (state == "RUNNING") {
        CircularProgressIndicator(
            color = SlateTextPrimary,
            strokeWidth = 1.dp,
            modifier = Modifier.size(12.dp)
        )
    } else {
        Box(
            modifier = Modifier
                .size(8.dp)
                .drawWithContent {
                    drawCircle(
                        color = when (state) {
                            "SUCCESS" -> AccentSuccess
                            "FAILED" -> Color.Red
                            "WAITING_APPROVAL" -> QuietWarning
                            "CANCELLED" -> SlateTextSecondary
                            else -> SlateTextSecondary
                        }
                    )
                }
        )
    }
}

@Composable
private fun ConnectorChip(connector: String?) {
    connector?.let {
        HermesConnectorPill(text = it)
    }
}

@Composable
private fun CategoryChip(category: String?) {
    val label = when (category?.lowercase()) {
        "tool" -> "Tool"
        "reasoning" -> "Thinking"
        "memory" -> "Memory"
        "approval" -> "Approval"
        "run" -> "Run"
        "session" -> "Session"
        else -> null
    } ?: return
    Surface(
        color = SlateSurfaceRaised,
        contentColor = SlateTextSecondary,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ActivityTimelineRow(
    thought: ThoughtFramePayload,
    showConnectorLine: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .drawWithContent {
                        drawCircle(
                            color = when (thought.state) {
                                "SUCCESS" -> AccentSuccess
                                "RUNNING" -> SlateTextPrimary
                                "FAILED" -> Color.Red
                                "WAITING_APPROVAL" -> QuietWarning
                                "CANCELLED" -> SlateTextSecondary
                                else -> SlateTextSecondary
                            }
                        )
                    }
            )

            if (showConnectorLine) {
                Canvas(modifier = Modifier.height(32.dp)) {
                    drawLine(
                        color = SlateBorder,
                        start = Offset(size.width / 2, 0f),
                        end = Offset(size.width / 2, size.height),
                        strokeWidth = 1.dp.toPx()
                    )
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = thought.activity,
                    color = SlateTextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CategoryChip(category = thought.category)
                    ConnectorChip(connector = thought.connector)
                }
            }

            thought.thought?.let { detail ->
                Text(
                    text = detail,
                    color = SlateTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
