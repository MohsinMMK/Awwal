package com.universal.messenger.ui

import com.universal.messenger.ui.theme.AwwalIcons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.universal.messenger.R
import com.universal.messenger.model.LiveStreamConnectionUi
import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.RunPhaseUi
import com.universal.messenger.model.RunStepUi
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.theme.AwwalExpressiveLoadingIndicator
import com.universal.messenger.ui.theme.AwwalConnectorPill
import com.universal.messenger.ui.theme.LocalAwwalTokens
import kotlinx.coroutines.delay

internal fun runActivityA11yDescription(
    activity: RunActivityUiState,
    expanded: Boolean,
    livePhaseLabel: String? = null
): String {
    val phase = livePhaseLabel ?: when (activity.phase) {
        RunPhaseUi.SUBMITTING -> "submitting"
        RunPhaseUi.RUNNING -> "running"
        RunPhaseUi.WAITING_APPROVAL -> "waiting for approval"
        RunPhaseUi.RECONNECTING -> "reconnecting"
        RunPhaseUi.COMPLETED -> "complete"
        RunPhaseUi.FAILED -> "failed"
        RunPhaseUi.STOPPED -> "stopped"
    }
    return "$phase, details ${if (expanded) "expanded" else "collapsed"}"
}

@Composable
fun RunActivityRow(
    activity: RunActivityUiState,
    hasVisibleReply: Boolean,
    isPolling: Boolean,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onCheckRun: (() -> Unit)? = null,
    /** T6-F1 transient live-stream state; applies only while the run is in flight. */
    liveConnection: LiveStreamConnectionUi? = null
) {
    var expanded by rememberSaveable(activity.stableId) { mutableStateOf(false) }
    LaunchedEffect(activity.phase) {
        if (activity.phase in TERMINAL_PHASES) expanded = false
    }
    val elapsed = rememberRunElapsed(activity)
    val live = liveConnection?.takeIf { activity.phase in LIVE_PHASES }
    val headline = when {
        live is LiveStreamConnectionUi.Reconnecting -> stringResource(R.string.run_live_reconnecting)
        live == LiveStreamConnectionUi.WaitingForNetwork -> stringResource(R.string.run_live_waiting_network)
        live == LiveStreamConnectionUi.Resumed -> stringResource(R.string.run_live_resumed)
        activity.phase == RunPhaseUi.COMPLETED -> "Completed in $elapsed"
        activity.phase == RunPhaseUi.RECONNECTING && !isPolling -> "Run still active on the VPS"
        else -> activity.headline
    }
    val livePhaseLabel = when (live) {
        is LiveStreamConnectionUi.Reconnecting -> stringResource(R.string.run_a11y_reconnecting_live)
        LiveStreamConnectionUi.WaitingForNetwork -> stringResource(R.string.run_a11y_waiting_network)
        else -> null
    }
    val showLoader = runActivityShowsLoader(activity.phase, hasVisibleReply, isPolling, live)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(ChatTestTags.ActivityRow)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics(mergeDescendants = true) {
                    stateDescription = runActivityA11yDescription(activity, expanded, livePhaseLabel)
                    if (activity.phase !in TERMINAL_PHASES) liveRegion = LiveRegionMode.Polite
                }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (live == LiveStreamConnectionUi.WaitingForNetwork) {
                // Decorative: the headline carries the meaning.
                Icon(
                    imageVector = AwwalIcons.WifiOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                RunStatusIndicator(activity.phase, showLoader)
            }
            Text(
                text = headline,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                // T6-F1: the live-stream cue must survive 200% font scale, so it may wrap.
                maxLines = if (live != null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (activity.phase !in TERMINAL_PHASES) {
                Text(
                    text = elapsed,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.clearAndSetSemantics { }
                )
            }
            Icon(
                imageVector = if (expanded) AwwalIcons.KeyboardArrowUp else AwwalIcons.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        when (live) {
            is LiveStreamConnectionUi.Reconnecting -> Text(
                text = stringResource(R.string.run_live_reconnect_attempt, live.attempt, live.maxAttempts),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                // Announced once via stateDescription, not on every attempt.
                modifier = Modifier
                    .padding(start = 34.dp, end = 8.dp, bottom = 4.dp)
                    .testTag(RunActivityTestTags.LiveAttempt)
                    .clearAndSetSemantics { }
            )
            LiveStreamConnectionUi.WaitingForNetwork -> Text(
                text = stringResource(R.string.run_live_waiting_network_detail),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 34.dp, end = 8.dp, bottom = 4.dp)
            )
            else -> Unit
        }
        if (activity.phase == RunPhaseUi.FAILED && onRetry != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 34.dp, end = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onRetry) { Text("Try again") }
            }
        }
        if (activity.phase == RunPhaseUi.RECONNECTING && !isPolling && onCheckRun != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 34.dp, end = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onCheckRun) { Text("Check again") }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = androidx.compose.animation.fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = androidx.compose.animation.fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 34.dp, end = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (activity.steps.isEmpty() && activity.error == null) {
                    Text(
                        text = "Waiting for the first activity update…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    activity.steps.forEach { RunStepRow(it) }
                }
                activity.error?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun RunStatusIndicator(phase: RunPhaseUi, showLoader: Boolean) {
    if (showLoader) {
        AwwalExpressiveLoadingIndicator(
            label = "Hermes activity in progress",
            size = 18.dp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(ChatTestTags.ActivityLoader)
        )
        return
    }
    val color = when (phase) {
        RunPhaseUi.COMPLETED -> LocalAwwalTokens.current.semantic.success
        RunPhaseUi.FAILED -> MaterialTheme.colorScheme.error
        RunPhaseUi.WAITING_APPROVAL -> LocalAwwalTokens.current.semantic.warning
        RunPhaseUi.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }
    Box(
        modifier = Modifier
            .size(10.dp)
            .drawBehind { drawCircle(color) }
    )
}

@Composable
private fun RunStepRow(step: RunStepUi) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            modifier = Modifier.padding(top = 5.dp).size(7.dp),
            shape = CircleShape,
            color = when (step.state) {
                "SUCCESS" -> LocalAwwalTokens.current.semantic.success
                "FAILED" -> MaterialTheme.colorScheme.error
                "WAITING_APPROVAL" -> LocalAwwalTokens.current.semantic.warning
                "CANCELLED" -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.primary
            }
        ) { }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = step.toolName ?: step.label,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            if (step.toolName != null && step.label != step.toolName) {
                Text(step.label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            step.detail?.let {
                Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                step.connector?.let { AwwalConnectorPill(text = it.take(32)) }
                step.durationMs?.takeIf { it >= 0 }?.let {
                    Text(formatStepDuration(it), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun rememberRunElapsed(activity: RunActivityUiState): String {
    var now by rememberSaveable(activity.stableId) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(activity.stableId, activity.phase, activity.completedAt) {
        if (activity.phase !in TERMINAL_PHASES) {
            while (true) {
                delay(1_000)
                now = System.currentTimeMillis()
            }
        }
    }
    val end = activity.completedAt ?: now
    return formatElapsed((end - activity.startedAt).coerceAtLeast(0L))
}

internal fun formatElapsed(durationMillis: Long): String {
    val seconds = durationMillis / 1_000
    val minutes = seconds / 60
    return if (minutes > 0) "${minutes}m ${seconds % 60}s" else "${seconds}s"
}

internal fun runActivityShowsLoader(
    phase: RunPhaseUi,
    hasVisibleReply: Boolean,
    isPolling: Boolean,
    liveConnection: LiveStreamConnectionUi? = null
): Boolean =
    liveConnection is LiveStreamConnectionUi.Reconnecting ||
        (phase == RunPhaseUi.RECONNECTING && isPolling) ||
        (phase in setOf(RunPhaseUi.SUBMITTING, RunPhaseUi.RUNNING) && !hasVisibleReply)

private fun formatStepDuration(durationMillis: Long): String = when {
    durationMillis >= 60_000 -> formatElapsed(durationMillis)
    durationMillis >= 1_000 -> "${durationMillis / 1_000}.${(durationMillis % 1_000) / 100}s"
    else -> "${durationMillis}ms"
}

internal object RunActivityTestTags {
    const val LiveAttempt = "run_activity_live_attempt"
}

private val LIVE_PHASES = setOf(RunPhaseUi.SUBMITTING, RunPhaseUi.RUNNING, RunPhaseUi.WAITING_APPROVAL)

private val TERMINAL_PHASES = setOf(RunPhaseUi.COMPLETED, RunPhaseUi.FAILED, RunPhaseUi.STOPPED)
