package com.universal.messenger.ui.input

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.ui.theme.LocalHermesTokens

@Composable
fun AttachmentPreviewStrip(
    attachments: List<InputAttachment>,
    onRemoveAttachment: (InputAttachment) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (attachments.isEmpty()) return

    val tokens = LocalHermesTokens.current
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        attachments.forEach { attachment ->
            AttachmentChip(
                attachment = attachment,
                onRemove = { onRemoveAttachment(attachment) },
                enabled = enabled
            )
        }
    }
}

@Composable
private fun AttachmentChip(
    attachment: InputAttachment,
    onRemove: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val tokens = LocalHermesTokens.current
    InputChip(
        modifier = modifier,
        selected = false,
        onClick = onRemove,
        enabled = enabled,
        label = {
            Column {
                Text(
                    text = attachment.displayName,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    text = "${attachment.sizeLabel} • ${attachment.statusLabel}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        },
        leadingIcon = {
            Text(
                text = attachment.type.badge,
                color = attachment.type.accent,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = tokens.spacing.xs)
            )
        },
        trailingIcon = {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Remove ${attachment.displayName}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = InputChipDefaults.inputChipColors(
            containerColor = tokens.surfaces.panelRaised,
            labelColor = MaterialTheme.colorScheme.onSurface
        ),
        border = InputChipDefaults.inputChipBorder(
            enabled = enabled,
            selected = false,
            borderColor = tokens.borders.default
        )
    )
}
