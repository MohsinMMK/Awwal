package com.universal.messenger.ui.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object AwwalTabLayout {
    val horizontalPadding: Dp = AwwalSpacing.md
    val topPadding: Dp = AwwalSpacing.sm
    val sectionSpacing: Dp = AwwalSpacing.md
    val contentBottomExtra: Dp = AwwalSpacing.xxl
    val dividerInset: Dp = 56.dp
    const val dividerAlpha: Float = 0.5f
    val avatarSize: Dp = 40.dp
}

fun Modifier.awwalTabScreen(
    includeStatusBarsPadding: Boolean,
    bottomPadding: Dp
): Modifier = this
    .then(if (includeStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
    .padding(
        start = AwwalTabLayout.horizontalPadding,
        end = AwwalTabLayout.horizontalPadding,
        top = AwwalTabLayout.topPadding,
        bottom = bottomPadding
    )

val AwwalTabListPadding = PaddingValues(bottom = AwwalTabLayout.contentBottomExtra)

@Composable
fun AwwalPageHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    /** T5-F2: optional end-aligned actions next to the title (e.g. a Refresh icon button). */
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(AwwalSpacing.xxs)
        ) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
        if (actions != null) {
            Row(verticalAlignment = Alignment.CenterVertically, content = actions)
        }
    }
}

@Composable
fun AwwalSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onBackground,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(
            start = AwwalSpacing.xs,
            bottom = AwwalSpacing.sm
        )
    )
}

@Composable
fun AwwalGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    AwwalTonalGroup(modifier = modifier, content = content)
}

@Composable
fun AwwalFormError(
    message: String?,
    modifier: Modifier = Modifier
) {
    message?.let { error ->
        Text(
            text = error,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = modifier
        )
    }
}
