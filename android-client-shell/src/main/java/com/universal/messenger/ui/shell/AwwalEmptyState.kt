package com.universal.messenger.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.ui.theme.LocalHermesTokens

@Composable
internal fun AwwalNetworkMotif(modifier: Modifier = Modifier) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val satelliteColor = MaterialTheme.colorScheme.surface
    val satelliteOutline = MaterialTheme.colorScheme.outline
    val centerColor = MaterialTheme.colorScheme.primaryContainer

    Box(
        modifier = modifier.size(width = 180.dp, height = 132.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val satellites = listOf(
                Offset(size.width * 0.14f, size.height * 0.26f),
                Offset(size.width * 0.84f, size.height * 0.18f),
                Offset(size.width * 0.86f, size.height * 0.82f)
            )
            satellites.forEach { satellite ->
                drawLine(lineColor, center, satellite, strokeWidth = 2.dp.toPx())
                drawCircle(satelliteColor, radius = 17.dp.toPx(), center = satellite)
                drawCircle(
                    satelliteOutline,
                    radius = 17.dp.toPx(),
                    center = satellite,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            drawCircle(centerColor, radius = 31.dp.toPx(), center = center)
        }
        Text(
            text = "A",
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun AwwalStatusLine(
    label: String,
    indicatorColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.xs)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(indicatorColor, CircleShape)
        )
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium
        )
    }
}
