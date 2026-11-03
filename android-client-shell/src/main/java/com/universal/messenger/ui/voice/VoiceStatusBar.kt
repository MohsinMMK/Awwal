package com.universal.messenger.ui.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.universal.messenger.R
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.LocalAwwalTokens

/**
 * Voice status bar shown above the composer while a reply is read aloud or voice mode is on.
 * The indeterminate Expressive `LoadingIndicator` runs while speaking or listening (semantics
 * cleared), the status text is a polite live region (except "Listening…", which the composer
 * already announces), Stop ends the current cycle and Close turns voice mode off.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun VoiceStatusBar(
    status: VoiceBarStatus,
    voiceModeOn: Boolean,
    agentName: String,
    onStop: () -> Unit,
    onTurnOff: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (status == VoiceBarStatus.Hidden) return
    val tokens = LocalAwwalTokens.current
    val active = status == VoiceBarStatus.Speaking ||
        status == VoiceBarStatus.ReadingReply ||
        status == VoiceBarStatus.Listening
    val text = when (status) {
        VoiceBarStatus.ReadingReply -> stringResource(R.string.voice_status_reading_reply, agentName)
        VoiceBarStatus.Speaking -> stringResource(R.string.voice_status_speaking)
        VoiceBarStatus.Listening -> stringResource(R.string.voice_status_listening)
        VoiceBarStatus.FocusDenied -> stringResource(R.string.voice_status_focus_denied)
        VoiceBarStatus.MicUnavailable -> stringResource(R.string.voice_status_mic_unavailable)
        VoiceBarStatus.DictationReady -> stringResource(R.string.voice_status_dictation_ready)
        VoiceBarStatus.VoiceModeIdle, VoiceBarStatus.Hidden -> stringResource(R.string.voice_status_mode_on)
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp)
            .padding(horizontal = tokens.spacing.sm)
            .testTag(ChatTestTags.VoiceStatusBar)
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 56.dp)
                .padding(start = tokens.spacing.md, end = tokens.spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
        ) {
            if (active) {
                LoadingIndicator(
                    modifier = Modifier
                        .size(32.dp)
                        .clearAndSetSemantics { },
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            } else {
                Icon(AwwalIcons.RecordVoiceOver, contentDescription = null)
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .weight(1f)
                    .semantics { if (status != VoiceBarStatus.Listening) liveRegion = LiveRegionMode.Polite }
            )
            if (active) {
                val stopLabel = stringResource(R.string.voice_stop)
                AwwalTooltip(label = stopLabel) {
                    FilledTonalIconButton(
                        onClick = onStop,
                        // Tonal default equals the bar's secondaryContainer; lift it to stay visible.
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(AwwalIcons.Stop, contentDescription = stopLabel)
                    }
                }
            }
            if (voiceModeOn) {
                val offLabel = stringResource(R.string.voice_turn_off)
                AwwalTooltip(label = offLabel) {
                    IconButton(onClick = onTurnOff) {
                        Icon(AwwalIcons.Close, contentDescription = offLabel)
                    }
                }
            }
        }
    }
}
