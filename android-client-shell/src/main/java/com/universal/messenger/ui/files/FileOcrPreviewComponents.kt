package com.universal.messenger.ui.files

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.model.HermesMockOcrFiles
import com.universal.messenger.model.MockOcrFile
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesSectionHeader

@Composable
fun FilePreviewStrip(
    files: List<MockOcrFile>,
    modifier: Modifier = Modifier
) {
    if (files.isEmpty()) return

    val tokens = LocalHermesTokens.current
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        files.forEach { file ->
            FileBadgePreview(file = file)
        }
    }
}

@Composable
fun FileBadgePreview(
    file: MockOcrFile,
    modifier: Modifier = Modifier
) {
    val tokens = LocalHermesTokens.current
    val attachment = file.attachment

    Surface(
        modifier = modifier,
        color = tokens.surfaces.panelRaised,
        shape = tokens.radius.largeShape,
        border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(tokens.spacing.md),
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = attachment.type.badge,
                color = attachment.type.accent,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .border(BorderStroke(tokens.spacing.xxs / 2, attachment.type.accent), tokens.radius.smallShape)
                    .background(attachment.type.accent.copy(alpha = 0.10f), tokens.radius.smallShape)
                    .padding(horizontal = tokens.spacing.sm, vertical = tokens.spacing.xs)
            )
            Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.xxs)) {
                Text(
                    text = attachment.displayName,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${file.kind.label} • ${attachment.sizeLabel} • ${attachment.statusLabel}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
                Text(
                    text = file.detail,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
fun MockFileOcrAttachmentDeck(
    modifier: Modifier = Modifier,
    files: List<MockOcrFile> = HermesMockOcrFiles
) {
    val tokens = LocalHermesTokens.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
    ) {
        HermesSectionHeader(
            eyebrow = "Attachments",
            title = "Mock files",
            subtitle = "Local previews only. Nothing uploads or mutates storage."
        )
        FilePreviewStrip(files = files)
    }
}
