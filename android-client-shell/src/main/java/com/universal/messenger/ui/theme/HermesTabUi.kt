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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal data class HermesGroupCardDefaults(
    val shape: Shape,
    val containerColor: Color,
    val borderColor: Color
)

internal data class HermesOutlinedFieldBorderDefaults(
    val focused: Color,
    val unfocused: Color
)

internal data class HermesDividerDefaults(
    val color: Color
)

internal data class HermesRevealChipDefaults(
    val containerColor: Color,
    val labelColor: Color
)

internal data class AwwalConnectedFilterChipDefaults(
    val containerColor: Color,
    val selectedContainerColor: Color,
    val labelColor: Color,
    val selectedLabelColor: Color,
    val borderColor: Color,
    val selectedBorderColor: Color,
    val shape: Shape
)

internal data class AwwalActionChipDefaults(
    val containerColor: Color,
    val labelColor: Color,
    val borderColor: Color,
    val disabledBorderColor: Color,
    val shape: Shape
)

internal data class AwwalInputChipDefaults(
    val containerColor: Color,
    val labelColor: Color,
    val borderColor: Color,
    val shape: Shape
)

internal data class AwwalFieldDefaults(
    val containerColor: Color,
    val focusedBorderColor: Color,
    val unfocusedBorderColor: Color,
    val textColor: Color
)

internal fun hermesGroupCardDefaults(tokens: HermesDesignTokens): HermesGroupCardDefaults =
    HermesGroupCardDefaults(
        shape = tokens.radius.largeShape,
        containerColor = tokens.controls.container,
        borderColor = tokens.controls.border
    )

internal fun hermesOutlinedFieldBorderDefaults(tokens: HermesDesignTokens): HermesOutlinedFieldBorderDefaults =
    HermesOutlinedFieldBorderDefaults(
        focused = tokens.controls.selectedContainer,
        unfocused = tokens.controls.border
    )

internal fun hermesDividerDefaults(tokens: HermesDesignTokens): HermesDividerDefaults =
    HermesDividerDefaults(
        color = tokens.controls.divider
    )

internal fun hermesRevealChipDefaults(tokens: HermesDesignTokens): HermesRevealChipDefaults =
    HermesRevealChipDefaults(
        containerColor = tokens.controls.container,
        labelColor = tokens.controls.content
    )

internal fun awwalConnectedFilterChipDefaults(tokens: HermesDesignTokens): AwwalConnectedFilterChipDefaults =
    AwwalConnectedFilterChipDefaults(
        containerColor = tokens.controls.container,
        selectedContainerColor = tokens.controls.selectedContainer,
        labelColor = tokens.controls.content,
        selectedLabelColor = tokens.controls.selectedContent,
        borderColor = tokens.controls.border,
        selectedBorderColor = tokens.controls.selectedContainer,
        shape = tokens.radius.pillShape
    )

internal fun awwalActionChipDefaults(tokens: HermesDesignTokens): AwwalActionChipDefaults =
    AwwalActionChipDefaults(
        containerColor = tokens.composer.item,
        labelColor = tokens.controls.content,
        borderColor = tokens.controls.border,
        disabledBorderColor = tokens.controls.divider,
        shape = tokens.radius.pillShape
    )

internal fun awwalInputChipDefaults(tokens: HermesDesignTokens): AwwalInputChipDefaults =
    AwwalInputChipDefaults(
        containerColor = tokens.composer.item,
        labelColor = tokens.controls.content,
        borderColor = tokens.controls.border,
        shape = tokens.radius.pillShape
    )

internal fun awwalFieldDefaults(tokens: HermesDesignTokens): AwwalFieldDefaults =
    AwwalFieldDefaults(
        containerColor = tokens.containers.highest,
        focusedBorderColor = tokens.controls.selectedContainer,
        unfocusedBorderColor = tokens.controls.border,
        textColor = tokens.controls.content
    )

object HermesTabLayout {
    val horizontalPadding: Dp = HermesSpacing.md
    val topPadding: Dp = HermesSpacing.sm
    val sectionSpacing: Dp = HermesSpacing.md
    val contentBottomExtra: Dp = HermesSpacing.xxl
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
    val tokens = LocalHermesTokens.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.xxs)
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
    val tokens = LocalHermesTokens.current
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(
            start = tokens.spacing.xs,
            bottom = tokens.spacing.xs
        )
    )
}

@Composable
fun HermesGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val defaults = hermesGroupCardDefaults(LocalHermesTokens.current)
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = defaults.shape,
        colors = CardDefaults.cardColors(containerColor = defaults.containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, defaults.borderColor)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

@Composable
fun HermesInsetDivider(modifier: Modifier = Modifier) {
    val defaults = hermesDividerDefaults(LocalHermesTokens.current)
    HorizontalDivider(
        modifier = modifier.padding(start = HermesTabLayout.dividerInset),
        color = defaults.color.copy(alpha = HermesTabLayout.dividerAlpha)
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
        modifier = modifier.minimumInteractiveComponentSize(),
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
    ) {
        Text(
            text = headline,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun hermesOutlinedFieldColors(): TextFieldColors =
    hermesOutlinedFieldBorderDefaults(LocalHermesTokens.current).let { defaults ->
        OutlinedTextFieldDefaults.colors(
            focusedBorderColor = defaults.focused,
            unfocusedBorderColor = defaults.unfocused
        )
    }

@Composable
fun awwalOutlinedFieldColors(): TextFieldColors =
    awwalFieldDefaults(LocalHermesTokens.current).let { defaults ->
        OutlinedTextFieldDefaults.colors(
            focusedContainerColor = defaults.containerColor,
            unfocusedContainerColor = defaults.containerColor,
            disabledContainerColor = defaults.containerColor,
            focusedBorderColor = defaults.focusedBorderColor,
            unfocusedBorderColor = defaults.unfocusedBorderColor,
            disabledBorderColor = defaults.unfocusedBorderColor.copy(alpha = 0.6f),
            focusedTextColor = defaults.textColor,
            unfocusedTextColor = defaults.textColor,
            disabledTextColor = defaults.textColor.copy(alpha = 0.6f)
        )
    }

@Composable
fun AwwalSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        placeholder = placeholder,
        supportingText = supportingText,
        singleLine = singleLine,
        modifier = modifier.minimumInteractiveComponentSize(),
        shape = LocalHermesTokens.current.radius.mediumShape,
        colors = awwalOutlinedFieldColors()
    )
}

@Composable
fun AwwalSecureField(
    value: String,
    onValueChange: (String) -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    placeholder: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions? = null,
    visualTransformation: VisualTransformation? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = label,
        placeholder = placeholder,
        singleLine = singleLine,
        modifier = modifier.minimumInteractiveComponentSize(),
        keyboardOptions = keyboardOptions ?: KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = visualTransformation ?: PasswordVisualTransformation(),
        shape = LocalHermesTokens.current.radius.mediumShape,
        colors = awwalOutlinedFieldColors()
    )
}

@Composable
fun AwwalConnectedFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color? = null,
    selectedContainerColor: Color? = null,
    labelColor: Color? = null,
    selectedLabelColor: Color? = null,
    borderColor: Color? = null,
    selectedBorderColor: Color? = null,
    shape: Shape? = null
) {
    val defaults = awwalConnectedFilterChipDefaults(LocalHermesTokens.current)
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier.minimumInteractiveComponentSize(),
        enabled = enabled,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = containerColor ?: defaults.containerColor,
            selectedContainerColor = selectedContainerColor ?: defaults.selectedContainerColor,
            labelColor = labelColor ?: defaults.labelColor,
            selectedLabelColor = selectedLabelColor ?: defaults.selectedLabelColor
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = borderColor ?: defaults.borderColor,
            selectedBorderColor = selectedBorderColor ?: defaults.selectedBorderColor,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.dp
        ),
        shape = shape ?: defaults.shape
    )
}

@Composable
fun AwwalActionChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color? = null,
    labelColor: Color? = null,
    borderColor: Color? = null,
    disabledBorderColor: Color? = null,
    shape: Shape? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    val defaults = awwalActionChipDefaults(LocalHermesTokens.current)
    AssistChip(
        onClick = onClick,
        label = label,
        modifier = modifier.minimumInteractiveComponentSize(),
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        colors = AssistChipDefaults.assistChipColors(
            containerColor = containerColor ?: defaults.containerColor,
            labelColor = labelColor ?: defaults.labelColor
        ),
        border = AssistChipDefaults.assistChipBorder(
            enabled = enabled,
            borderColor = borderColor ?: defaults.borderColor,
            disabledBorderColor = disabledBorderColor ?: defaults.disabledBorderColor
        ),
        shape = shape ?: defaults.shape
    )
}

@Composable
fun AwwalInputChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color? = null,
    labelColor: Color? = null,
    borderColor: Color? = null,
    shape: Shape? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    val defaults = awwalInputChipDefaults(LocalHermesTokens.current)
    InputChip(
        selected = selected,
        onClick = onClick,
        label = label,
        modifier = modifier.minimumInteractiveComponentSize(),
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        colors = InputChipDefaults.inputChipColors(
            containerColor = containerColor ?: defaults.containerColor,
            labelColor = labelColor ?: defaults.labelColor
        ),
        border = InputChipDefaults.inputChipBorder(
            enabled = enabled,
            selected = selected,
            borderColor = borderColor ?: defaults.borderColor
        ),
        shape = shape ?: defaults.shape
    )
}

@Composable
fun HermesRevealChip(
    expanded: Boolean,
    expandLabel: String,
    collapseLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val defaults = hermesRevealChipDefaults(LocalHermesTokens.current)
    AssistChip(
        onClick = onClick,
        label = { Text(if (expanded) collapseLabel else expandLabel) },
        modifier = modifier.minimumInteractiveComponentSize(),
        colors = AssistChipDefaults.assistChipColors(
            containerColor = defaults.containerColor,
            labelColor = defaults.labelColor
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
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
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
        modifier = modifier.minimumInteractiveComponentSize()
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
