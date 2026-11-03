package com.universal.messenger.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Icon
import androidx.compose.ui.res.stringResource
import com.universal.messenger.R
import com.universal.messenger.ui.theme.AwwalIcons

@Composable
fun MessageContextMenuHost(
    message: ChatMessageUi,
    onRetry: ((Int) -> Unit)?,
    onDelete: ((Int) -> Unit)?,
    modifier: Modifier = Modifier,
    onCopied: (() -> Unit)? = null,
    onReadAloud: ((ChatMessageUi) -> Unit)? = null,
    isSpeaking: Boolean = false,
    onStopReading: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    if (message.isStreaming) {
        Box(modifier = modifier) { content() }
        return
    }

    val context = LocalContext.current
    var menuOpen by remember(message.id) { mutableStateOf(false) }
    var confirmDelete by remember(message.id) { mutableStateOf(false) }
    val canRetry = message.author == ChatMessageAuthor.User &&
        message.messageId > 0 &&
        message.deliveryStatus in setOf("failed", "queued")
    val canDelete = message.messageId > 0
    val canReadAloud = message.author == ChatMessageAuthor.Assistant && onReadAloud != null
    val readAloudLabel = stringResource(if (isSpeaking) R.string.read_aloud_stop else R.string.read_aloud)
    fun toggleReadAloud() {
        if (isSpeaking) onStopReading?.invoke() else onReadAloud?.invoke(message)
    }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete message?") },
            text = { Text("This message will be removed from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDelete(message.messageId)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }

    val accessibilityActions = buildList {
        add(CustomAccessibilityAction("Copy message") {
            copyMessageText(context, message.text)
            onCopied?.invoke()
            true
        })
        if (canReadAloud) {
            add(CustomAccessibilityAction(readAloudLabel) {
                toggleReadAloud()
                true
            })
        }
        if (canRetry && onRetry != null) {
            add(CustomAccessibilityAction("Retry send") {
                onRetry(message.messageId)
                true
            })
        }
        if (canDelete && onDelete != null) {
            add(CustomAccessibilityAction("Delete message") {
                confirmDelete = true
                true
            })
        }
    }

    Box(
        modifier = modifier
            .semantics { customActions = accessibilityActions }
            .pointerInput(message.id) {
                detectTapGestures(onLongPress = { menuOpen = true })
            }
    ) {
        content()
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("Copy") },
                onClick = {
                    copyMessageText(context, message.text)
                    onCopied?.invoke()
                    menuOpen = false
                }
            )
            if (canReadAloud) {
                DropdownMenuItem(
                    text = { Text(readAloudLabel) },
                    leadingIcon = { Icon(AwwalIcons.VolumeUp, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        toggleReadAloud()
                    }
                )
            }
            if (canRetry && onRetry != null) {
                DropdownMenuItem(
                    text = { Text("Retry send") },
                    onClick = {
                        onRetry(message.messageId)
                        menuOpen = false
                    }
                )
            }
            if (canDelete && onDelete != null) {
                DropdownMenuItem(
                    text = { Text("Delete") },
                    onClick = {
                        confirmDelete = true
                        menuOpen = false
                    }
                )
            }
        }
    }
}

private fun copyMessageText(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Awwal message", text))
}
