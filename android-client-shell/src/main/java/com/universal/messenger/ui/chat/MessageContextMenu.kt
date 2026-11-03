package com.universal.messenger.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.rememberUpdatedState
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
    onEdit: ((Int) -> Unit)? = null,
    onRegenerate: ((Int) -> Unit)? = null,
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
    // Agent bubbles carry Room ids since T3-F2; deletion stays a user-message action.
    val canDelete = message.author == ChatMessageAuthor.User && message.messageId > 0
    val canEdit = message.canEdit && message.author == ChatMessageAuthor.User && onEdit != null
    val canRegenerate = message.canRegenerate && message.author == ChatMessageAuthor.Assistant && onRegenerate != null
    val copyLabel = stringResource(R.string.message_copy)
    val copyActionLabel = stringResource(R.string.message_copy_action)
    val editLabel = stringResource(if (message.editAsNewMessage) R.string.message_edit_as_new else R.string.message_edit)
    val editActionLabel = if (message.editAsNewMessage) editLabel else stringResource(R.string.message_edit_action)
    val regenerateLabel = stringResource(R.string.message_regenerate)
    val retryLabel = stringResource(R.string.message_retry_send)
    val deleteLabel = stringResource(R.string.message_delete)
    val deleteActionLabel = stringResource(R.string.message_delete_action)
    val canReadAloud = message.author == ChatMessageAuthor.Assistant && onReadAloud != null
    val readAloudLabel = stringResource(if (isSpeaking) R.string.read_aloud_stop else R.string.read_aloud)
    fun toggleReadAloud() {
        if (isSpeaking) onStopReading?.invoke() else onReadAloud?.invoke(message)
    }
    // Any touch stops speech (ChatShell observes touch-down in the Initial pass), so by the time a
    // long-press opens the menu, this bubble is no longer speaking. Capture the state at press
    // start (still the last composed value while the down event is dispatched) so the touch menu
    // still offers "Stop reading" for the bubble that was speaking.
    val currentIsSpeaking by rememberUpdatedState(isSpeaking)
    var speakingAtPress by remember(message.id) { mutableStateOf(false) }
    var menuForSpeaking by remember(message.id) { mutableStateOf(false) }
    val menuReadAloudLabel = stringResource(if (menuForSpeaking) R.string.read_aloud_stop else R.string.read_aloud)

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
        add(CustomAccessibilityAction(copyActionLabel) {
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
        if (canEdit) {
            add(CustomAccessibilityAction(editActionLabel) {
                onEdit?.invoke(message.messageId)
                true
            })
        }
        if (canRegenerate) {
            add(CustomAccessibilityAction(regenerateLabel) {
                onRegenerate?.invoke(message.messageId)
                true
            })
        }
        if (canRetry && onRetry != null) {
            add(CustomAccessibilityAction(retryLabel) {
                onRetry(message.messageId)
                true
            })
        }
        if (canDelete && onDelete != null) {
            add(CustomAccessibilityAction(deleteActionLabel) {
                confirmDelete = true
                true
            })
        }
    }

    Box(
        modifier = modifier
            .semantics { customActions = accessibilityActions }
            .pointerInput(message.id) {
                detectTapGestures(
                    onPress = { speakingAtPress = currentIsSpeaking },
                    onLongPress = {
                        menuForSpeaking = speakingAtPress || currentIsSpeaking
                        menuOpen = true
                    }
                )
            }
    ) {
        content()
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(copyLabel) },
                leadingIcon = { Icon(AwwalIcons.ContentCopy, contentDescription = null) },
                onClick = {
                    copyMessageText(context, message.text)
                    onCopied?.invoke()
                    menuOpen = false
                }
            )
            if (canReadAloud) {
                DropdownMenuItem(
                    text = { Text(menuReadAloudLabel) },
                    leadingIcon = { Icon(AwwalIcons.VolumeUp, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        // The press usually stopped speech already; Stop then stays stopped.
                        if (menuForSpeaking) onStopReading?.invoke() else onReadAloud?.invoke(message)
                    }
                )
            }
            if (canEdit) {
                DropdownMenuItem(
                    text = { Text(editLabel) },
                    leadingIcon = { Icon(AwwalIcons.Edit, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onEdit?.invoke(message.messageId)
                    }
                )
            }
            if (canRegenerate) {
                DropdownMenuItem(
                    text = { Text(regenerateLabel) },
                    leadingIcon = { Icon(AwwalIcons.Refresh, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onRegenerate?.invoke(message.messageId)
                    }
                )
            }
            if (canRetry && onRetry != null) {
                DropdownMenuItem(
                    text = { Text(retryLabel) },
                    leadingIcon = { Icon(AwwalIcons.Refresh, contentDescription = null) },
                    onClick = {
                        onRetry(message.messageId)
                        menuOpen = false
                    }
                )
            }
            if (canDelete && onDelete != null) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(deleteLabel) },
                    leadingIcon = { Icon(AwwalIcons.Delete, contentDescription = null) },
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
