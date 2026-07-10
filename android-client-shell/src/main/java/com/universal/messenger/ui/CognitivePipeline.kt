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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            text = "Details hidden. Switch modes to inspect activity logs.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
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
        expanded = isExpanded,
        modifier = modifier.clickable(role = Role.Button) { isExpanded = !isExpanded }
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
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    thickness = 1.dp,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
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
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    expanded: Boolean? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val borderPulseAlpha = if (latestThought.state == "RUNNING") {
        val infiniteTransition = rememberInfiniteTransition(label = "pulse")
        val alpha by infiniteTransition.animateFloat(
            initialValue = 0.2f,
            targetValue = 0.8f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "alpha"
        )
        alpha
    } else {
        1f
    }

    val pulseBorderColor = MaterialTheme.colorScheme.onSurfaceVariant
    val idleBorderColor = MaterialTheme.colorScheme.outlineVariant
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .semantics {
                stateDescription = buildString {
                    append(thoughtA11yDescription(latestThought))
                    expanded?.let {
                        append(if (it) ", details expanded" else ", details collapsed")
                    }
                }
                if (latestThought.state == "RUNNING") {
                    liveRegion = LiveRegionMode.Polite
                }
            }
            .drawWithContent {
                drawContent()
                if (latestThought.state == "RUNNING") {
                    drawRect(
                        color = pulseBorderColor.copy(alpha = borderPulseAlpha),
                        style = Stroke(width = 1.dp.toPx())
                    )
            }
        },
        color = LocalHermesTokens.current.surfaces.panel,
        shape = LocalHermesTokens.current.radius.largeShape,
        border = if (latestThought.state != "RUNNING") {
            BorderStroke(1.dp, idleBorderColor)
        } else {
            null
        }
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
            text = thought.activity,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ActivityStatusIndicator(state: String) {
    if (state == "RUNNING") {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.onSurface,
            strokeWidth = 1.dp,
            modifier = Modifier.size(12.dp)
        )
    } else {
        val statusColor = when (state) {
            "SUCCESS" -> MaterialTheme.colorScheme.tertiary
            "FAILED" -> MaterialTheme.colorScheme.error
            "WAITING_APPROVAL" -> QuietWarning
            "CANCELLED" -> MaterialTheme.colorScheme.onSurfaceVariant
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
        Box(
            modifier = Modifier
                .size(8.dp)
                .drawWithContent { drawCircle(color = statusColor) }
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
        color = LocalHermesTokens.current.surfaces.panelRaised,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = LocalHermesTokens.current.radius.pillShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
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
    val statusColor = when (thought.state) {
        "SUCCESS" -> MaterialTheme.colorScheme.tertiary
        "RUNNING" -> MaterialTheme.colorScheme.onSurface
        "FAILED" -> MaterialTheme.colorScheme.error
        "WAITING_APPROVAL" -> QuietWarning
        "CANCELLED" -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val connectorColor = MaterialTheme.colorScheme.outlineVariant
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
                        drawCircle(color = statusColor)
                    }
            )

            if (showConnectorLine) {
                Canvas(modifier = Modifier.height(32.dp)) {
                    drawLine(
                        color = connectorColor,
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
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Normal,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
