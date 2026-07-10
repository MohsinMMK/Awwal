package com.universal.messenger.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object HermesTabLayout {
    val horizontalPadding: Dp = HermesAppTokens.spacing.md
    val topPadding: Dp = HermesAppTokens.spacing.sm
    val sectionSpacing: Dp = HermesAppTokens.spacing.md
    val contentBottomExtra: Dp = HermesAppTokens.spacing.xxl
    val dividerInset: Dp = 56.dp
    const val dividerAlpha: Float = 0.5f
    val avatarSize: Dp = 40.dp
}

fun Modifier.hermesTabScreen(
    includeStatusBarsPadding: Boolean,
    bottomPadding: Dp
): Modifier = this
    .then(if (includeStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
    .padding(
        start = HermesTabLayout.horizontalPadding,
        end = HermesTabLayout.horizontalPadding,
        top = HermesTabLayout.topPadding,
        bottom = bottomPadding
    )

val HermesTabListPadding = PaddingValues(bottom = HermesTabLayout.contentBottomExtra)

@Composable
fun HermesPageHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(HermesAppTokens.spacing.xxs)
    ) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
fun HermesSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(
            start = HermesAppTokens.spacing.xs,
            bottom = HermesAppTokens.spacing.xs
        )
    )
}

@Composable
fun HermesGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = LocalHermesTokens.current.radius.largeShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, LocalHermesTokens.current.borders.subtle)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

@Composable
fun HermesInsetDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(start = HermesTabLayout.dividerInset),
        color = LocalHermesTokens.current.borders.subtle.copy(alpha = HermesTabLayout.dividerAlpha)
    )
}

@Composable
fun HermesIconListRow(
    icon: ImageVector,
    headline: String,
    supporting: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    ListItem(
        modifier = modifier,
        headlineContent = {
            Text(
                text = headline,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
        },
        supportingContent = {
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = trailing,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
fun hermesOutlinedFieldColors(): TextFieldColors =
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = LocalHermesTokens.current.borders.focus,
        unfocusedBorderColor = LocalHermesTokens.current.borders.subtle
    )

@Composable
fun HermesRevealChip(
    expanded: Boolean,
    expandLabel: String,
    collapseLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AssistChip(
        onClick = onClick,
        label = { Text(if (expanded) collapseLabel else expandLabel) },
        modifier = modifier,
        colors = AssistChipDefaults.assistChipColors(
            containerColor = LocalHermesTokens.current.surfaces.panelRaised,
            labelColor = MaterialTheme.colorScheme.onSurface
        )
    )
}

@Composable
fun HermesPrimaryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(label)
    }
}

@Composable
fun HermesTertiaryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
    ) {
        Text(label)
    }
}

@Composable
fun HermesFormError(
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