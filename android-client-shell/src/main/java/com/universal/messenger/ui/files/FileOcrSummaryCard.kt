package com.universal.messenger.ui.files

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.model.ExtractedOcrSummary
import com.universal.messenger.model.HermesReceiptOcrSummary
import com.universal.messenger.ui.theme.HermesDarkTokens

@Composable
fun FileOcrSummaryCard(
    summary: ExtractedOcrSummary,
    modifier: Modifier = Modifier
) {
    val tokens = HermesDarkTokens

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = tokens.radius.largeShape,
        colors = CardDefaults.cardColors(containerColor = tokens.surfaces.panelRaised),
        border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default)
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.md)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.xs)) {
                Text(
                    text = "FILES / OCR RESULT",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = summary.fileName,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${summary.fileType} • ${summary.confidenceLabel}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium
                )
            }

            Text(
                text = summary.summary,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )

            Column(verticalArrangement = Arrangement.spacedBy(tokens.spacing.sm)) {
                summary.extractedFields.forEach { (label, value) ->
                    OcrFieldRow(label = label, value = value)
                }
            }

            Text(
                text = "Mock only — no OCR service, upload, or file storage.",
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .background(tokens.surfaces.input, tokens.radius.mediumShape)
                    .padding(horizontal = tokens.spacing.sm, vertical = tokens.spacing.xs)
            )
        }
    }
}

@Composable
fun MockFileOcrSummaryCard(modifier: Modifier = Modifier) {
    FileOcrSummaryCard(summary = HermesReceiptOcrSummary, modifier = modifier)
}

@Composable
private fun OcrFieldRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val tokens = HermesDarkTokens
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(tokens.surfaces.input, tokens.radius.mediumShape)
            .padding(horizontal = tokens.spacing.md, vertical = tokens.spacing.sm),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label.uppercase(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold
        )
    }
}
