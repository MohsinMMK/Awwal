package com.universal.messenger.ui.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.R
import com.universal.messenger.prefs.AppearanceSettings
import com.universal.messenger.prefs.ThemeMode
import com.universal.messenger.ui.theme.AwwalGroupDivider
import com.universal.messenger.ui.theme.AwwalIconContainer
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.LocalAwwalTokens

/**
 * T5-F4 Settings > Appearance rows: a single-choice segmented theme picker (System is the
 * recommended default) and the Material You dynamic color toggle (Android 12+ only).
 */
@Composable
internal fun ColumnScope.AppearanceSettingsRows(
    appearance: AppearanceSettings,
    dynamicColorSupported: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit
) {
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp),
        leadingContent = { AwwalIconContainer(icon = AwwalIcons.DarkMode) },
        supportingContent = {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = LocalAwwalTokens.current.spacing.xs)
            ) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    val description = themeModeContentDescription(mode)
                    SegmentedButton(
                        selected = appearance.themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = ThemeMode.entries.size),
                        modifier = Modifier
                            .testTag("theme-mode-${mode.name}")
                            .semantics { contentDescription = description },
                        label = { Text(themeModeLabel(mode)) }
                    )
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    ) {
        Text(
            text = stringResource(R.string.settings_theme_title),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
    }
    AwwalGroupDivider()
    val dynamicEnabled = dynamicColorSupported
    ListItem(
        checked = appearance.dynamicColor && dynamicEnabled,
        onCheckedChange = onDynamicColorChange,
        enabled = dynamicEnabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .testTag("dynamic-color-toggle"),
        leadingContent = { AwwalIconContainer(icon = AwwalIcons.Palette) },
        trailingContent = {
            // onCheckedChange = null: the switch is decorative and its state merges into the
            // toggleable list item (one focus stop, "On/Off").
            Switch(
                checked = appearance.dynamicColor && dynamicEnabled,
                onCheckedChange = null,
                enabled = dynamicEnabled
            )
        },
        supportingContent = {
            Text(
                text = if (dynamicEnabled) {
                    stringResource(R.string.settings_dynamic_color_supporting)
                } else {
                    stringResource(R.string.settings_dynamic_color_unsupported)
                },
                style = MaterialTheme.typography.bodyMedium
            )
        },
        // Checked must not recolor the text; the Switch carries the state.
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            selectedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            selectedContentColor = MaterialTheme.colorScheme.onSurface,
            selectedLeadingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        )
    ) {
        Text(
            text = stringResource(R.string.settings_dynamic_color_title),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun themeModeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.System -> stringResource(R.string.settings_theme_system)
    ThemeMode.Light -> stringResource(R.string.settings_theme_light)
    ThemeMode.Dark -> stringResource(R.string.settings_theme_dark)
}

@Composable
private fun themeModeContentDescription(mode: ThemeMode): String = when (mode) {
    ThemeMode.System -> stringResource(R.string.settings_theme_system_cd)
    ThemeMode.Light -> stringResource(R.string.settings_theme_light_cd)
    ThemeMode.Dark -> stringResource(R.string.settings_theme_dark_cd)
}
