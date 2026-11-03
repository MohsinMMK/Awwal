package com.universal.messenger.ui.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.R
import com.universal.messenger.prefs.VoiceSettings
import androidx.compose.ui.graphics.vector.ImageVector
import com.universal.messenger.ui.theme.AwwalGroupDivider
import com.universal.messenger.ui.theme.AwwalIconContainer
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.AwwalTonalGroup
import com.universal.messenger.ui.theme.LocalAwwalTokens

/** One toggle row: the expressive toggleable `ListItem(checked, onCheckedChange)` with a `Switch`. */
@Composable
internal fun VoiceToggleRow(
    icon: ImageVector,
    headline: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true
) {
    ListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
        leadingContent = { AwwalIconContainer(icon = icon) },
        supportingContent = supporting?.let { text -> { Text(text, style = MaterialTheme.typography.bodyMedium) } },
        // The row owns the toggle semantics; onCheckedChange = null avoids a second focus stop.
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            selectedContainerColor = Color.Transparent,
            // A switch row keeps the same text colours on and off; the Switch shows the state.
            selectedContentColor = MaterialTheme.colorScheme.onSurface,
            selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedLeadingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedTrailingContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    ) {
        Text(headline, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}

/**
 * "Voice" group of Chat options: voice mode (T2-F2), listen after replies, automatic send of
 * dictated messages, and the on-device recognition preference (T2-F1; API 31+ only when an
 * on-device recogniser exists). Dependent rows are disabled until their parent is on.
 * [ttsUnavailableMessage] disables voice mode and explains why (informational, no deep link).
 */
@Composable
fun VoiceSettingsGroup(
    settings: VoiceSettings,
    onDeviceRecognitionAvailable: Boolean,
    ttsUnavailableMessage: String?,
    onUpdate: ((VoiceSettings) -> VoiceSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalAwwalTokens.current
    val ttsAvailable = ttsUnavailableMessage == null
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(tokens.spacing.md)) {
        Text(
            text = stringResource(R.string.voice_settings_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        AwwalTonalGroup {
            VoiceToggleRow(
                icon = AwwalIcons.RecordVoiceOver,
                headline = stringResource(R.string.voice_setting_mode),
                supporting = ttsUnavailableMessage ?: stringResource(R.string.voice_setting_mode_supporting),
                checked = settings.voiceModeEnabled && ttsAvailable,
                enabled = ttsAvailable,
                onCheckedChange = { checked -> onUpdate { it.copy(voiceModeEnabled = checked) } }
            )
            AwwalGroupDivider()
            VoiceToggleRow(
                icon = AwwalIcons.Mic,
                headline = stringResource(R.string.voice_setting_listen),
                supporting = stringResource(R.string.voice_setting_listen_supporting),
                checked = settings.autoListenAfterReply,
                enabled = ttsAvailable && settings.voiceModeEnabled,
                onCheckedChange = { checked -> onUpdate { it.copy(autoListenAfterReply = checked) } }
            )
            AwwalGroupDivider()
            VoiceToggleRow(
                icon = AwwalIcons.Send,
                headline = stringResource(R.string.voice_setting_auto_send),
                supporting = stringResource(R.string.voice_setting_auto_send_supporting),
                checked = settings.autoSendDictation,
                enabled = ttsAvailable && settings.autoListenAfterReply,
                onCheckedChange = { checked -> onUpdate { it.copy(autoSendDictation = checked) } }
            )
            if (onDeviceRecognitionAvailable) {
                AwwalGroupDivider()
                VoiceToggleRow(
                    icon = AwwalIcons.Lock,
                    headline = stringResource(R.string.voice_setting_on_device),
                    supporting = stringResource(R.string.voice_setting_on_device_supporting),
                    checked = settings.preferOnDeviceRecognition,
                    onCheckedChange = { checked -> onUpdate { it.copy(preferOnDeviceRecognition = checked) } }
                )
            }
        }
    }
}
