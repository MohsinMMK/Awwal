package com.universal.messenger.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.ui.theme.LocalHermesTokens
import com.universal.messenger.ui.theme.HermesFormError
import com.universal.messenger.ui.theme.HermesGroupCard
import com.universal.messenger.ui.theme.HermesInsetDivider

fun buildSlashCommandText(
    commandName: String,
    args: Map<String, String>,
    freeform: String = ""
): String {
    val argTail = args.entries
        .filter { it.value.isNotBlank() }
        .joinToString(" ") { (key, value) -> "$key=$value" }
        .trim()
    return listOf("/$commandName", argTail, freeform.trim())
        .filter { it.isNotBlank() }
        .joinToString(" ")
}

@Composable
fun CommandPaletteDialog(
    commands: List<InputCommandChip>,
    onDismiss: () -> Unit,
    onRunCommand: (InputCommandChip, Map<String, String>, String) -> Unit
) {
    var selectedCommandId by rememberSaveable { mutableStateOf<String?>(null) }
    val argValues = remember { mutableStateMapOf<String, String>() }
    var freeform by rememberSaveable { mutableStateOf("") }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }

    val selected = commands.firstOrNull { it.id == selectedCommandId }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(LocalHermesTokens.current.spacing.lg)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)
            ) {
                Text("Command palette", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Manifest-driven slash commands from the connected agent.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                if (selected == null) {
                    HermesGroupCard {
                        Column(modifier = Modifier.padding(vertical = LocalHermesTokens.current.spacing.xs)) {
                            commands.forEachIndexed { index, command ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedCommandId = command.id
                                            argValues.clear()
                                            command.args.forEach { arg ->
                                                argValues[arg.name] = ""
                                            }
                                            freeform = ""
                                            validationError = null
                                        }
                                        .padding(LocalHermesTokens.current.spacing.md)
                                ) {
                                    Text(command.label, style = MaterialTheme.typography.titleSmall)
                                    if (command.description.isNotBlank()) {
                                        Text(
                                            command.description,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    if (command.args.isNotEmpty()) {
                                        Text(
                                            text = command.args.joinToString { arg ->
                                                val suffix = if (arg.required) "*" else ""
                                                "${arg.name}$suffix"
                                            },
                                            color = MaterialTheme.colorScheme.tertiary,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                                if (index < commands.lastIndex) {
                                    HermesInsetDivider()
                                }
                            }
                        }
                    }
                } else {
                    Text(selected.label, style = MaterialTheme.typography.titleMedium)
                    if (selected.description.isNotBlank()) {
                        Text(
                            selected.description,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    selected.args.forEach { arg ->
                        OutlinedTextField(
                            value = argValues[arg.name] ?: "",
                            onValueChange = { value -> argValues[arg.name] = value },
                            label = { Text(arg.name + if (arg.required) " *" else "") },
                            supportingText = {
                                if (arg.description.isNotBlank()) {
                                    Text(arg.description)
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (selected.args.isEmpty()) {
                        OutlinedTextField(
                            value = freeform,
                            onValueChange = { freeform = it },
                            label = { Text("Optional input") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    HermesFormError(message = validationError)
                    Row(horizontalArrangement = Arrangement.spacedBy(LocalHermesTokens.current.spacing.sm)) {
                        TextButton(onClick = {
                            selectedCommandId = null
                            validationError = null
                        }) {
                            Text("Back")
                        }
                        Button(
                            onClick = {
                                val missing = selected.args
                                    .filter { it.required }
                                    .firstOrNull { requiredArg -> (argValues[requiredArg.name] ?: "").isBlank() }
                                if (missing != null) {
                                    validationError = "Enter ${missing.name} before running."
                                    return@Button
                                }
                                val args = selected.args.associate { spec ->
                                    spec.name to (argValues[spec.name] ?: "")
                                }
                                val commandName = selected.slashName ?: selected.label.removePrefix("/")
                                onRunCommand(selected, args, buildSlashCommandText(commandName, args, freeform))
                                onDismiss()
                            }
                        ) {
                            Text("Run command")
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(androidx.compose.ui.Alignment.End)) {
                    Text("Close")
                }
            }
        }
    }
}