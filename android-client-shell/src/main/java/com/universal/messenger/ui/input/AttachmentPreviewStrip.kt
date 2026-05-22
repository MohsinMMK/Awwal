package com.universal.messenger.ui.input

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.ui.theme.HermesDarkTokens

@Composable
fun AttachmentPreviewStrip(
    attachments: List<InputAttachment>,
    onRemoveAttachment: (InputAttachment) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (attachments.isEmpty()) return

    val tokens = HermesDarkTokens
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
    val tokens = HermesDarkTokens
    Row(
        modifier = modifier
            .border(BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default), tokens.radius.largeShape)
            .background(tokens.surfaces.panelRaised, tokens.radius.largeShape)
            .padding(start = tokens.spacing.sm, top = tokens.spacing.xs, bottom = tokens.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
    ) {
        Text(
            text = attachment.type.badge,
            color = attachment.type.accent,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .border(BorderStroke(tokens.spacing.xxs / 2, attachment.type.accent), tokens.radius.smallShape)
                .padding(horizontal = tokens.spacing.xs, vertical = tokens.spacing.xxs)
        )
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
        IconButton(
            onClick = onRemove,
            enabled = enabled,
            modifier = Modifier.size(tokens.spacing.xxl)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Remove ${attachment.displayName}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(tokens.spacing.lg)
            )
        }
    }
}
