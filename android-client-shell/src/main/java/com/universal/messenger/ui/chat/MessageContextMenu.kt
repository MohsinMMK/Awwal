package com.universal.messenger.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageContextMenuHost(
    message: ChatMessageUi,
    onRetry: ((Int) -> Unit)?,
    onDelete: ((Int) -> Unit)?,
    onCopied: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (message.isStreaming) {
        Box(modifier = modifier) { content() }
        return
    }

    val context = LocalContext.current
    var menuOpen by remember(message.id) { mutableStateOf(false) }
    val canRetry = message.author == ChatMessageAuthor.User &&
        message.messageId > 0 &&
        message.deliveryStatus in setOf("failed", "queued")
    val canDelete = message.messageId > 0

    Box(
        modifier = modifier.combinedClickable(
            onClick = { menuOpen = true },
            onLongClick = { menuOpen = true }
        )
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
                        onDelete(message.messageId)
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