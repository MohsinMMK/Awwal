package com.universal.messenger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.model.ThoughtFramePayload
import com.universal.messenger.ui.theme.HermesConnectorPill
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.AwwalExpressiveLoadingIndicator
import com.universal.messenger.ui.chat.ChatTestTags
import kotlinx.coroutines.delay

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
        ActivityTitle(thought = latestThought)
        Text(
            text = "${thoughts.size} log${if (thoughts.size == 1) "" else "s"}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = "Details hidden. Switch modes to inspect activity logs.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LivePipelineCard(
    thoughts: List<ThoughtFramePayload>,
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }
    val latestThought = thoughts.last()
    LaunchedEffect(latestThought.state) {
        if (latestThought.state in setOf("SUCCESS", "FAILED", "CANCELLED")) isExpanded = false
    }
    val startedAt = thoughts.firstNotNullOfOrNull { it.timestampMillis }
    var now by remember(latestThought.runId, startedAt) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(latestThought.state, latestThought.runId, startedAt) {
        if (latestThought.state == "RUNNING" || latestThought.state == "WAITING_APPROVAL") {
            while (true) {
                delay(1_000)
                now = System.currentTimeMillis()
            }
        }
    }
    val elapsed = startedAt?.let { formatElapsed((now - it).coerceAtLeast(0L)) }
    val headline = if (latestThought.state == "SUCCESS" && elapsed != null) {
        "Completed in $elapsed"
    } else {
        latestThought.activity
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(ChatTestTags.ActivityRow)
                .clickable(role = Role.Button) { isExpanded = !isExpanded }
                .semantics(mergeDescendants = true) {
                    stateDescription = buildString {
                        append(thoughtA11yDescription(latestThought))
                        append(if (isExpanded) ", details expanded" else ", details collapsed")
                    }
                    if (latestThought.state == "RUNNING") liveRegion = LiveRegionMode.Polite
                }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActivityStatusIndicator(state = latestThought.state)
            Text(
                text = headline,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (latestThought.state != "SUCCESS" && elapsed != null) {
                Text(
                    text = elapsed,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
            }
            ConnectorChip(connector = latestThought.connector)
            androidx.compose.material3.Icon(
                imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
        AnimatedVisibility(visible = isExpanded) {
            Column(
                modifier = Modifier
                    .padding(start = 26.dp, bottom = 8.dp)
                    .fillMaxWidth()
            ) {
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

private fun formatElapsed(durationMillis: Long): String {
    val seconds = durationMillis / 1_000
    val minutes = seconds / 60
    return if (minutes > 0) "${minutes}m ${seconds % 60}s" else "${seconds}s"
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
    val borderColor = if (latestThought.state == "RUNNING") {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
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
            },
        color = LocalHermesTokens.current.surfaces.panel,
        shape = LocalHermesTokens.current.radius.largeShape,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun ActivityTitle(thought: ThoughtFramePayload) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ActivityStatusIndicator(state = thought.state)
        Text(
            text = thought.activity,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ActivityStatusIndicator(state: String) {
    if (state == "RUNNING") {
        AwwalExpressiveLoadingIndicator(
            label = "Agent activity running",
            color = MaterialTheme.colorScheme.onSurface,
            size = 18.dp
        )
    } else {
        val statusColor = when (state) {
            "SUCCESS" -> MaterialTheme.colorScheme.tertiary
            "FAILED" -> MaterialTheme.colorScheme.error
            "WAITING_APPROVAL" -> LocalHermesTokens.current.semantic.warning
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
    connector?.trim()?.takeIf { it.isNotEmpty() }?.let {
        HermesConnectorPill(text = it.take(32))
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActivityTimelineRow(
    thought: ThoughtFramePayload,
    showConnectorLine: Boolean
) {
    val statusColor = when (thought.state) {
        "SUCCESS" -> MaterialTheme.colorScheme.tertiary
        "RUNNING" -> MaterialTheme.colorScheme.onSurface
        "FAILED" -> MaterialTheme.colorScheme.error
        "WAITING_APPROVAL" -> LocalHermesTokens.current.semantic.warning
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
            Text(
                text = thought.activity,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CategoryChip(category = thought.category)
                ConnectorChip(connector = thought.connector)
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
            thought.durationMs?.takeIf { it >= 0 }?.let { duration ->
                Text(
                    text = if (duration >= 1_000) "${duration / 1_000}.${(duration % 1_000) / 100}s" else "${duration}ms",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
