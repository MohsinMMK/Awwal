package com.universal.messenger.ui.chat

import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.universal.messenger.R
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.viewmodel.MessageEditMode
import com.universal.messenger.viewmodel.MessageEditSession

/**
 * T3-F2 banner above the composer while the last message is being edited. A Material 3 `ListItem`
 * (content-slot overload; the `headlineContent` overload is deprecated in 1.5) announced as a polite
 * live region. While the rewind is submitting, a `LoadingIndicator` replaces the close button.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditMessageBanner(
    editing: MessageEditSession,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val submittingDescription = stringResource(R.string.edit_banner_submitting_description)
    ListItem(
        modifier = modifier
            .testTag(ChatTestTags.EditBanner)
            .semantics { liveRegion = LiveRegionMode.Polite },
        leadingContent = { Icon(AwwalIcons.Edit, contentDescription = null) },
        supportingContent = {
            Text(
                text = when {
                    editing.isSubmitting -> stringResource(R.string.edit_banner_submitting)
                    editing.mode == MessageEditMode.CopyToComposer -> stringResource(R.string.edit_banner_copy_note)
                    else -> editing.originalText
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingContent = {
            if (editing.isSubmitting) {
                LoadingIndicator(
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = submittingDescription }
                )
            } else {
                val cancelLabel = stringResource(R.string.edit_banner_cancel)
                AwwalTooltip(label = cancelLabel) {
                    IconButton(onClick = onCancel) {
                        Icon(AwwalIcons.Close, contentDescription = cancelLabel)
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Text(stringResource(R.string.edit_banner_title))
    }
}
