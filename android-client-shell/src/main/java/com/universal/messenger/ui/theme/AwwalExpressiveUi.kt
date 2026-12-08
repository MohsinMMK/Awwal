package com.universal.messenger.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** App-owned wrappers keep experimental Expressive APIs localized and replaceable. */
@Composable
fun AwwalTonalGroup(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    shape: Shape = MaterialTheme.shapes.extraLarge,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        shape = shape
    ) {
        Column(content = content)
    }
}

@Composable
fun AwwalSectionTitle(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        // Subordinate to the titleLarge app bar title: M3 list subheaders are smaller and
        // primary-tinted so the page title stays the strongest heading on screen.
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .padding(
                start = LocalAwwalTokens.current.spacing.xs,
                bottom = LocalAwwalTokens.current.spacing.sm
            )
            .semantics { heading() }
    )
}

@Composable
fun AwwalActionRow(
    icon: ImageVector,
    headline: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null
) {
    ListItem(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp),
        leadingContent = { AwwalIconContainer(icon = icon) },
        supportingContent = supporting?.let { supportingText ->
            {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingContent = trailingContent ?: { AwwalListChevron() },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    ) {
        Text(
            text = headline,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

/** Use only for genuine single-choice rows so selection semantics remain truthful. */
@Composable
fun AwwalSelectableRow(
    icon: ImageVector,
    headline: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null
) {
    ListItem(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp),
        leadingContent = {
            AwwalIconContainer(
                icon = icon,
                containerColor = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        },
        supportingContent = supporting?.let { supportingText ->
            {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        trailingContent = trailingContent,
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Text(
            text = headline,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun AwwalIconContainer(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = 40.dp
) {
    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = containerColor
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = contentColor
            )
        }
    }
}

@Composable
fun AwwalListChevron(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(36.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = AwwalIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun AwwalGroupDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(start = 56.dp),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

/** Adds long-press, hover, and keyboard-focus help to compact icon actions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AwwalTooltip(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
            positioning = TooltipAnchorPosition.Above
        ),
        tooltip = {
            PlainTooltip {
                Text(text = label)
            }
        },
        state = rememberTooltipState(),
        modifier = modifier,
        content = content
    )
}

/**
 * Places either a short count or a status dot on an existing avatar/icon without duplicating
 * accessibility output. The owning row must describe the underlying status and count.
 */
@Composable
fun AwwalStatusBadge(
    containerColor: Color,
    modifier: Modifier = Modifier,
    count: Int = 0,
    borderColor: Color = MaterialTheme.colorScheme.background,
    content: @Composable () -> Unit
) {
    BadgedBox(
        badge = {
            if (count > 0) {
                Badge(containerColor = containerColor) {
                    Text(text = if (count > 99) "99+" else count.toString())
                }
            } else {
                Badge(
                    modifier = Modifier.border(BorderStroke(2.dp, borderColor), CircleShape),
                    containerColor = containerColor
                )
            }
        },
        modifier = modifier,
        content = { content() }
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AwwalExpressiveLoadingIndicator(
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    announce: Boolean = false
) {
    val accessibilityModifier = if (announce) {
        Modifier.semantics {
            liveRegion = LiveRegionMode.Polite
            stateDescription = label
        }
    } else {
        Modifier.clearAndSetSemantics { }
    }
    LoadingIndicator(
        modifier = modifier
            .size(size)
            .then(accessibilityModifier),
        color = color
    )
}

@Composable
fun AwwalLoadingState(
    label: String,
    modifier: Modifier = Modifier,
    supporting: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AwwalExpressiveLoadingIndicator(
            label = label,
            size = 32.dp,
            announce = false
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(LocalAwwalTokens.current.spacing.xxs)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            supporting?.let { supportingText ->
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
