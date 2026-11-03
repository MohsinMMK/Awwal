package com.universal.messenger.ui.input

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.universal.messenger.R
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.LocalAwwalTokens

/**
 * Material 3 Expressive formatting toolbar for the composer (bold, italic, inline code, bulleted
 * list, link). It is the official `HorizontalFloatingToolbar` (kept expanded; the component also
 * stays expanded while TalkBack is on) with `IconToggleButton`s for inline styles, following the
 * formatting-toolbar example in the Material Components FloatingToolbar documentation.
 */
@Composable
fun ComposerFormattingToolbar(
    state: TextFieldState,
    enabled: Boolean,
    onRequestLink: () -> Unit,
    modifier: Modifier = Modifier
) {
    HorizontalFloatingToolbar(
        expanded = true,
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
        modifier = modifier.testTag(ChatTestTags.FormattingToolbar)
    ) {
        InlineToggle(state, InlineMarker.Bold, AwwalIcons.FormatBold, R.string.composer_format_bold, enabled)
        InlineToggle(state, InlineMarker.Italic, AwwalIcons.FormatItalic, R.string.composer_format_italic, enabled)
        InlineToggle(state, InlineMarker.Code, AwwalIcons.Code, R.string.composer_format_code, enabled)
        val bulletsLabel = stringResource(R.string.composer_format_bullets)
        AwwalTooltip(label = bulletsLabel) {
            IconButton(
                onClick = { state.applyMarkdownEdit { text, start, end -> toggleBulletList(text, start, end) } },
                enabled = enabled
            ) {
                Icon(AwwalIcons.FormatListBulleted, contentDescription = bulletsLabel)
            }
        }
        val linkLabel = stringResource(R.string.composer_format_link)
        AwwalTooltip(label = linkLabel) {
            IconButton(onClick = onRequestLink, enabled = enabled) {
                Icon(AwwalIcons.Link, contentDescription = linkLabel)
            }
        }
    }
}

@Composable
private fun InlineToggle(
    state: TextFieldState,
    marker: InlineMarker,
    icon: ImageVector,
    labelRes: Int,
    enabled: Boolean
) {
    val label = stringResource(labelRes)
    val checked by remember(state, marker) {
        derivedStateOf {
            isInlineActive(state.text.toString(), state.selection.min, state.selection.max, marker)
        }
    }
    val applied = stringResource(R.string.composer_format_applied)
    val notApplied = stringResource(R.string.composer_format_not_applied)
    AwwalTooltip(label = label) {
        IconToggleButton(
            checked = checked,
            onCheckedChange = {
                state.applyMarkdownEdit { text, start, end -> toggleInline(text, start, end, marker) }
            },
            shapes = IconButtonDefaults.toggleableShapes(),
            enabled = enabled,
            colors = IconButtonDefaults.iconToggleButtonColors(
                checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ),
            modifier = Modifier.semantics { stateDescription = if (checked) applied else notApplied }
        ) {
            Icon(icon, contentDescription = label)
        }
    }
}

/**
 * Collects a link label and an http(s) URL with two state-based text fields. Insert stays disabled
 * until [isValidLinkUrl] accepts the URL; a non-empty invalid URL shows the error supporting text.
 */
@Composable
fun InsertLinkDialog(
    initialLabel: String,
    onDismiss: () -> Unit,
    onInsert: (label: String, url: String) -> Unit
) {
    val tokens = LocalAwwalTokens.current
    val labelState = rememberTextFieldState(initialLabel)
    val urlState = rememberTextFieldState()
    val url by remember(urlState) { derivedStateOf { urlState.text.toString().trim() } }
    val valid by remember(urlState) { derivedStateOf { isValidLinkUrl(url) } }
    val showError = url.isNotEmpty() && !valid
    fun insert() {
        if (valid) onInsert(labelState.text.toString(), url)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.composer_link_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)) {
                TextField(
                    state = labelState,
                    label = { Text(stringResource(R.string.composer_link_text_label)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().testTag(ComposerFormattingTestTags.LinkLabel)
                )
                TextField(
                    state = urlState,
                    label = { Text(stringResource(R.string.composer_link_url_label)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    isError = showError,
                    supportingText = if (showError) {
                        { Text(stringResource(R.string.composer_link_url_error)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false
                    ),
                    onKeyboardAction = KeyboardActionHandler { insert() },
                    modifier = Modifier.fillMaxWidth().testTag(ComposerFormattingTestTags.LinkUrl)
                )
            }
        },
        confirmButton = {
            Button(onClick = ::insert, enabled = valid) {
                Text(stringResource(R.string.composer_link_insert))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.composer_link_cancel)) }
        }
    )
}

object ComposerFormattingTestTags {
    const val LinkLabel = "composer_link_label"
    const val LinkUrl = "composer_link_url"
}
