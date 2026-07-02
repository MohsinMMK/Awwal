package com.universal.messenger.ui.input

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.ui.theme.LocalHermesTokens

@Composable
fun CommandChipRow(
    commands: List<InputCommandChip>,
    onCommandSelected: (InputCommandChip) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showDescription: Boolean = false
) {
    val tokens = LocalHermesTokens.current
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.sm)
    ) {
        commands.forEach { command ->
            AssistChip(
                onClick = { onCommandSelected(command) },
                enabled = enabled,
                label = {
                    if (showDescription && command.description.isNotBlank()) {
                        Column {
                            Text(text = command.label)
                            Text(
                                text = command.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Text(text = command.label)
                    }
                },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = tokens.surfaces.panelRaised,
                    labelColor = MaterialTheme.colorScheme.onSurface
                ),
                border = AssistChipDefaults.assistChipBorder(
                    enabled = enabled,
                    borderColor = tokens.borders.default,
                    disabledBorderColor = tokens.borders.subtle
                )
            )
        }
    }
}
