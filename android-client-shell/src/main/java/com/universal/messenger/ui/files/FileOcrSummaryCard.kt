package com.universal.messenger.ui.files

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.universal.messenger.model.ExtractedOcrSummary
import com.universal.messenger.model.HermesReceiptOcrSummary
import com.universal.messenger.ui.theme.HermesAppTokens
import com.universal.messenger.ui.theme.HermesSectionHeader
import com.universal.messenger.ui.theme.HermesSurfaceCard

@Composable
fun FileOcrSummaryCard(
    summary: ExtractedOcrSummary,
    modifier: Modifier = Modifier
) {
    HermesSurfaceCard(
        modifier = modifier,
        borderColor = HermesAppTokens.borders.default
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.md)) {
            HermesSectionHeader(
                eyebrow = "File OCR",
                title = summary.fileName,
                subtitle = "${summary.fileType} • ${summary.confidenceLabel}"
            )

            Text(
                text = summary.summary,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )

            Column(verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.sm)) {
                summary.extractedFields.forEach { (label, value) ->
                    OcrFieldRow(label = label, value = value)
                }
            }

            Text(
                text = "Mock only — no OCR service, upload, or file storage.",
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .background(HermesAppTokens.surfaces.input, HermesAppTokens.radius.mediumShape)
                    .padding(horizontal = HermesAppTokens.spacing.sm, vertical = HermesAppTokens.spacing.xs)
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
    val tokens = HermesAppTokens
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
