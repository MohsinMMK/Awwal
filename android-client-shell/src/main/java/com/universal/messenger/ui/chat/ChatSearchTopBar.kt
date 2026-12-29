package com.universal.messenger.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.material3.AppBarWithSearch
import androidx.compose.material3.ExpandedDockedSearchBarWithGap
import androidx.compose.material3.ExpandedFullScreenContainedSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.universal.messenger.R
import com.universal.messenger.ui.theme.AwwalIcons
import com.universal.messenger.ui.theme.AwwalTooltip
import com.universal.messenger.ui.theme.LocalAwwalTokens

/**
 * T3-F3 top bar while searching: `AppBarWithSearch` (the only `@ExperimentalMaterial3Api` piece, opted in here
 * only) plus `ExpandedFullScreenContainedSearchBar` on compact widths or `ExpandedDockedSearchBarWithGap` from
 * medium width up, following the official AppBarWithSearch samples.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatSearchTopBar(
    textFieldState: TextFieldState,
    searchBarState: SearchBarState,
    useDocked: Boolean,
    result: ConversationSearchResult,
    currentIndex: Int,
    partialHistory: Boolean,
    onClose: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onHitClick: (MessageSearchHit) -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val searchBarColors = if (useDocked) {
        SearchBarDefaults.colors()
    } else {
        SearchBarDefaults.containedColors(state = searchBarState)
    }
    val appBarColors = SearchBarDefaults.appBarWithSearchColors(searchBarColors = searchBarColors)
    val collapsed = searchBarState.currentValue == SearchBarValue.Collapsed
    val positionText = if (result.matches.isNotEmpty() && currentIndex >= 0) {
        stringResource(R.string.search_position, currentIndex + 1, result.matches.size)
    } else if (result.query.isNotEmpty()) {
        stringResource(R.string.search_no_matches)
    } else {
        ""
    }
    var positionOverflows by remember { mutableStateOf(false) }
    // At large font scales the always-visible actions would squeeze the collapsed field to a few glyphs: the
    // query gets the room, the "n of m" label moves into the field's state description (still announced), and
    // the clear button waits until the bar is expanded. Previous/Next stay, they are the find-bar's purpose.
    val largeFont = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    val positionInField = collapsed && positionText.isNotEmpty() && (largeFont || positionOverflows)
    val placeholder = stringResource(R.string.search_placeholder)
    val clearLabel = stringResource(R.string.search_clear)
    val inputField: @Composable () -> Unit = {
        SearchBarDefaults.InputField(
            textFieldState = textFieldState,
            searchBarState = searchBarState,
            onSearch = { onSearch() },
            modifier = Modifier
                .testTag(ChatTestTags.SearchBar)
                .semantics {
                    traversalIndex = -1f
                    // When the "n of m" label is hidden or does not fit, keep it in the field's state.
                    if (positionInField) {
                        stateDescription = positionText
                        // The visible label is gone: still announce "n of m" politely when it changes.
                        if (largeFont) liveRegion = LiveRegionMode.Polite
                    }
                },
            placeholder = { Text(text = placeholder, modifier = Modifier.clearAndSetSemantics {}) },
            leadingIcon = { Icon(AwwalIcons.Search, contentDescription = null) },
            trailingIcon = {
                if (textFieldState.text.isNotEmpty() && !(largeFont && collapsed)) {
                    AwwalTooltip(label = clearLabel) {
                        IconButton(onClick = { textFieldState.clearText() }) {
                            Icon(AwwalIcons.Close, contentDescription = clearLabel)
                        }
                    }
                }
            },
            inputTransformation = InputTransformation.maxLengthReject(SEARCH_QUERY_MAX_LENGTH),
            colors = appBarColors.searchBarColors.inputFieldColors
        )
    }
    val closeLabel = stringResource(R.string.search_close)
    val previousLabel = stringResource(R.string.search_previous)
    val nextLabel = stringResource(R.string.search_next)
    val canNavigate = result.matches.size > 1

    AppBarWithSearch(
        state = searchBarState,
        inputField = inputField,
        modifier = modifier,
        colors = appBarColors,
        navigationIcon = {
            AwwalTooltip(label = closeLabel) {
                IconButton(onClick = onClose) {
                    Icon(AwwalIcons.ArrowBack, contentDescription = closeLabel)
                }
            }
        },
        actions = {
            if (collapsed && result.query.isNotEmpty()) {
                if (!largeFont) {
                    Text(
                        text = positionText,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        onTextLayout = { layout -> positionOverflows = layout.hasVisualOverflow },
                        modifier = Modifier
                            .testTag(ChatTestTags.SearchMatchCount)
                            .graphicsLayer { alpha = if (positionOverflows) 0f else 1f }
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .padding(horizontal = LocalAwwalTokens.current.spacing.xs)
                    )
                }
                AwwalTooltip(label = previousLabel) {
                    IconButton(
                        onClick = onPrevious,
                        enabled = canNavigate,
                        modifier = Modifier.testTag(ChatTestTags.SearchPrevious)
                    ) {
                        Icon(AwwalIcons.KeyboardArrowUp, contentDescription = previousLabel)
                    }
                }
                AwwalTooltip(label = nextLabel) {
                    IconButton(
                        onClick = onNext,
                        enabled = canNavigate,
                        modifier = Modifier.testTag(ChatTestTags.SearchNext)
                    ) {
                        Icon(AwwalIcons.KeyboardArrowDown, contentDescription = nextLabel)
                    }
                }
            }
        }
    )
    if (useDocked) {
        ExpandedDockedSearchBarWithGap(
            state = searchBarState,
            inputField = inputField,
            modifier = Modifier.testTag(ChatTestTags.SearchDocked),
            colors = searchBarColors
        ) {
            SearchResultsContent(result, partialHistory, onHitClick)
        }
    } else {
        ExpandedFullScreenContainedSearchBar(
            state = searchBarState,
            inputField = inputField,
            modifier = Modifier.testTag(ChatTestTags.SearchFullScreen),
            colors = searchBarColors
        ) {
            SearchResultsContent(result, partialHistory, onHitClick)
        }
    }
}

@Composable
private fun ColumnScope.SearchResultsContent(
    result: ConversationSearchResult,
    partialHistory: Boolean,
    onHitClick: (MessageSearchHit) -> Unit
) {
    val tokens = LocalAwwalTokens.current
    val summary = when {
        result.query.isEmpty() -> stringResource(R.string.search_empty_hint)
        result.matches.isEmpty() -> stringResource(R.string.search_no_matches)
        result.capped -> stringResource(R.string.search_capped)
        else -> stringResource(
            R.string.search_summary,
            pluralStringResource(R.plurals.search_matches, result.matches.size, result.matches.size),
            pluralStringResource(R.plurals.search_messages, result.hits.size, result.hits.size)
        )
    }
    Column(modifier = Modifier.fillMaxWidth().semantics { isTraversalGroup = true }) {
        Text(
            text = summary,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .testTag(ChatTestTags.SearchMatchCount)
                // Updated only after the debounce, never per keystroke.
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = tokens.spacing.lg, vertical = tokens.spacing.sm)
        )
        if (partialHistory && result.query.isNotEmpty()) {
            Text(
                text = stringResource(R.string.search_local_only),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = tokens.spacing.lg)
            )
        }
        if (result.hits.isNotEmpty()) {
            val highlight = SpanStyle(
                background = MaterialTheme.colorScheme.tertiaryContainer,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                fontWeight = FontWeight.SemiBold
            )
            LazyColumn(
                modifier = Modifier
                    .testTag(ChatTestTags.SearchResults)
                    .semantics { collectionInfo = CollectionInfo(rowCount = result.hits.size, columnCount = 1) }
            ) {
                items(result.hits, key = { it.itemId }) { hit ->
                    val countText = pluralStringResource(R.plurals.search_matches, hit.matchCount, hit.matchCount)
                    val description = stringResource(
                        R.string.search_hit_description,
                        hit.authorLabel,
                        hit.timestamp,
                        hit.snippet,
                        countText
                    )
                    ListItem(
                        onClick = { onHitClick(hit) },
                        modifier = Modifier.semantics { contentDescription = description },
                        overlineContent = { Text(hit.authorLabel) },
                        supportingContent = { Text(hit.timestamp) },
                        trailingContent = if (hit.matchCount > 1) {
                            { Text(countText) }
                        } else {
                            null
                        }
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                append(hit.snippet)
                                hit.snippetRanges.forEach { range ->
                                    val end = (range.last + 1).coerceAtMost(hit.snippet.length)
                                    if (range.first in 0 until end) addStyle(highlight, range.first, end)
                                }
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/** Font scale from which the collapsed find bar gives the query priority over the visible position label. */
private const val LARGE_FONT_SCALE = 1.5f
