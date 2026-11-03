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
import com.universal.messenger.ui.theme.AwwalGroupDivider
import com.universal.messenger.ui.theme.AwwalTonalGroup
import com.universal.messenger.ui.theme.LocalAwwalTokens

/** One toggle row: the expressive toggleable `ListItem(checked, onCheckedChange)` with a `Switch`. */
@Composable
internal fun VoiceToggleRow(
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
        supportingContent = supporting?.let { text -> { Text(text, style = MaterialTheme.typography.bodyMedium) } },
        // The row owns the toggle semantics; onCheckedChange = null avoids a second focus stop.
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            selectedContainerColor = Color.Transparent
        )
    ) {
        Text(headline, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}

/**
 * "Voice" group of Chat options. T2-F1 contributes the on-device recognition preference (API 31+,
 * only when an on-device recogniser exists); [extraRows] lets voice mode (T2-F2) add its toggles.
 */
@Composable
fun VoiceSettingsGroup(
    settings: VoiceSettings,
    onDeviceRecognitionAvailable: Boolean,
    onUpdate: ((VoiceSettings) -> VoiceSettings) -> Unit,
    modifier: Modifier = Modifier,
    extraRows: (@Composable () -> Unit)? = null
) {
    if (!onDeviceRecognitionAvailable && extraRows == null) return
    val tokens = LocalAwwalTokens.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(tokens.spacing.md)) {
        Text(
            text = stringResource(R.string.voice_settings_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        AwwalTonalGroup {
            extraRows?.invoke()
            if (onDeviceRecognitionAvailable) {
                if (extraRows != null) AwwalGroupDivider()
                VoiceToggleRow(
                    headline = stringResource(R.string.voice_setting_on_device),
                    supporting = stringResource(R.string.voice_setting_on_device_supporting),
                    checked = settings.preferOnDeviceRecognition,
                    onCheckedChange = { checked -> onUpdate { it.copy(preferOnDeviceRecognition = checked) } }
                )
            }
        }
    }
}
