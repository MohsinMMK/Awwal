package com.universal.messenger.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@Immutable
internal data class AwwalFloatingDockAction(
    val icon: ImageVector,
    val contentDescription: String,
    val selected: Boolean,
    val onClick: () -> Unit
)

internal object AwwalExpressiveFloatingDockDefaults {
    val BottomOffset = 16.dp
    val ContentBottomPadding = 128.dp
    val ToolbarItemSize = 48.dp
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AwwalExpressiveFloatingDock(
    actions: List<AwwalFloatingDockAction>,
    onPrimaryAction: () -> Unit,
    modifier: Modifier = Modifier,
    primaryActionContentDescription: String = "Connect agent"
) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
            toolbarContainerColor = Color.Transparent,
            toolbarContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        expandedShadowElevation = 0.dp,
        collapsedShadowElevation = 0.dp,
        floatingActionButton = {
            FloatingToolbarDefaults.VibrantFloatingActionButton(
                onClick = onPrimaryAction
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = primaryActionContentDescription
                )
            }
        },
        contentPadding = PaddingValues(horizontal = 8.dp),
        content = {
            actions.forEach { action ->
                DockActionButton(action = action)
            }
        }
    )
}

@Composable
private fun RowScope.DockActionButton(action: AwwalFloatingDockAction) {
    if (action.selected) {
        FilledIconButton(
            onClick = action.onClick,
            modifier = Modifier.size(AwwalExpressiveFloatingDockDefaults.ToolbarItemSize),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = action.contentDescription
            )
        }
    } else {
        IconButton(
            onClick = action.onClick,
            modifier = Modifier.size(AwwalExpressiveFloatingDockDefaults.ToolbarItemSize)
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = action.contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
