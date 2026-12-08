package com.universal.messenger.ui.theme

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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

/**
 * Content padding for a top-level or Settings sub-page list.
 *
 * [bottomPadding] (navigation bar and FAB clearance from the shell) must be *content* padding, not
 * padding around the list: the list then runs to the navigation bar and its last items scroll up
 * past the FAB. As layout padding it cut the viewport 88dp short, which clipped the Agents empty
 * state and hid the Home empty state entirely in landscape.
 */
fun awwalTabListPadding(bottomPadding: Dp): PaddingValues =
    PaddingValues(bottom = AwwalTabLayout.contentBottomExtra + bottomPadding)

/**
 * The one header used by every top-level destination (Home, Agents, Settings) and
 * the Settings sub-screens: the official pinned small [TopAppBar].
 *
 * Consistency rules (see docs/material3-expressive-ui-guide.md):
 * - Same container color whether or not content is scrolled underneath, so the bar never
 *   "pops" between destinations.
 * - Status-bar inset is applied by the bar itself through [TopAppBarDefaults.windowInsets];
 *   pass `includeStatusBarsPadding = false` only when a parent already consumed it.
 * - The title is announced as a heading by TalkBack (use [AwwalAppBarTitle]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AwwalTopAppBar(
    title: @Composable () -> Unit,
    includeStatusBarsPadding: Boolean,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = title,
        modifier = modifier,
        navigationIcon = navigationIcon,
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.background
        ),
        windowInsets = if (includeStatusBarsPadding) {
            TopAppBarDefaults.windowInsets
        } else {
            WindowInsets(0, 0, 0, 0)
        }
    )
}

/** App bar title text with heading semantics so TalkBack users can jump between headings. */
@Composable
fun AwwalAppBarTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.semantics { heading() }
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
