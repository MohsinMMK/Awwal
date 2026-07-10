package com.universal.messenger.ui.thoughts

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.universal.messenger.model.ThoughtDisplayMode
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesSectionHeader

@Composable
fun ThoughtModeSelector(
    selectedMode: ThoughtDisplayMode,
    onModeSelected: (ThoughtDisplayMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalHermesTokens.current
    val hapticView = LocalView.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
            ),
        color = tokens.surfaces.panel,
        shape = tokens.radius.largeShape,
        border = BorderStroke(1.dp, tokens.borders.subtle)
    ) {
        Column(
            modifier = Modifier.padding(tokens.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(tokens.spacing.md)
        ) {
            HermesSectionHeader(
                eyebrow = "Thought visibility",
                title = "Activity visibility",
                subtitle = selectedMode.description
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
            ) {
                ThoughtDisplayMode.entries.forEach { mode ->
                    FilterChip(
                        selected = mode == selectedMode,
                        onClick = {
                            hapticView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            onModeSelected(mode)
                        },
                        label = { Text(mode.label) },
                        modifier = Modifier.height(34.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = tokens.surfaces.panelRaised,
                            selectedContainerColor = tokens.borders.focus.copy(alpha = 0.16f),
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = mode == selectedMode,
                            borderColor = tokens.borders.subtle,
                            selectedBorderColor = tokens.borders.focus
                        )
                    )
                }
            }
        }
    }
}
