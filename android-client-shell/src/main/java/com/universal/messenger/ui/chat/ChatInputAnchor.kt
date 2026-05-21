package com.universal.messenger.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.universal.messenger.ui.theme.HermesDarkTokens

@Composable
fun ChatInputAnchor(
    placeholder: String,
    modifier: Modifier = Modifier,
    onAttachClick: () -> Unit = {},
    onSendClick: (String) -> Unit = {}
) {
    val tokens = HermesDarkTokens
    var draft by remember { mutableStateOf("") }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = tokens.surfaces.app,
        border = BorderStroke(tokens.spacing.xxs / 2, tokens.borders.subtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.md)
        ) {
            IconButton(
                onClick = onAttachClick,
                modifier = Modifier
                    .size(tokens.spacing.xxl + tokens.spacing.sm)
                    .border(BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default), tokens.radius.pillShape)
                    .background(tokens.surfaces.panelRaised, tokens.radius.pillShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add attachment",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(tokens.spacing.xl)
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .border(BorderStroke(tokens.spacing.xxs / 2, tokens.borders.default), tokens.radius.pillShape)
                    .background(tokens.surfaces.input, tokens.radius.pillShape)
                    .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.md)
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    decorationBox = { innerTextField ->
                        if (draft.isBlank()) {
                            Text(
                                text = placeholder,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        innerTextField()
                    }
                )
            }
            IconButton(
                onClick = {
                    val prompt = draft.trim()
                    if (prompt.isNotEmpty()) {
                        onSendClick(prompt)
                        draft = ""
                    }
                },
                modifier = Modifier
                    .size(tokens.spacing.xxl + tokens.spacing.sm)
                    .background(MaterialTheme.colorScheme.primary, tokens.radius.pillShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Send,
                    contentDescription = "Send message",
                    tint = tokens.surfaces.app,
                    modifier = Modifier.size(tokens.spacing.xl)
                )
            }
        }
    }
}
