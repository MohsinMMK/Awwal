package com.universal.messenger.ui.chat

import com.universal.messenger.ui.theme.AwwalIcons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.widthIn
import com.universal.messenger.ui.states.ConnectionStatusBanner
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import com.universal.messenger.viewmodel.MessageEditMode
import com.universal.messenger.viewmodel.MessageEditSession
import com.universal.messenger.R
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.CommandCompletionUi
import com.universal.messenger.model.InputCommandChip
import com.universal.messenger.model.NoAgentSelectedState
import com.universal.messenger.model.ConnectionBannerUi
import com.universal.messenger.model.RunActivityUiState
import com.universal.messenger.model.StreamingState
import com.universal.messenger.model.isActive
import com.universal.messenger.ui.theme.LocalAwwalTokens
import com.universal.messenger.voice.VoiceInputUiState
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.withContext
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.rememberContainedSearchBarState
import androidx.compose.material3.rememberSearchBarWithGapState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalLocale
import androidx.window.core.layout.WindowSizeClass
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** Search recomputes after typing settles, so results and live-region announcements never run per keystroke. */
private const val SEARCH_DEBOUNCE_MILLIS = 150L

private data class TimelineLayoutSnapshot(
    val viewportHeight: Int,
    val totalItems: Int,
    val lastVisibleIndex: Int,
    val lastVisibleBottom: Int
)

@Composable
fun ChatShell(
    activeAgentName: String,
    modifier: Modifier = Modifier,
    activeAgentSubtitle: String = "Connected agent",
    messages: List<ChatMessageUi>,
    listState: LazyListState,
    timelineItems: List<ChatTimelineItem> = messages.toBubbleTimelineItems(),
    inputPlaceholder: String = "Message Agent...",
    runActivity: RunActivityUiState? = null,
    attachments: List<InputAttachment> = emptyList(),
    commands: List<InputCommandChip> = emptyList(),
    commandCompletions: List<CommandCompletionUi> = emptyList(),
    commandCompletionReplaceFrom: Int = 0,
    isStreaming: Boolean = false,
    streamingState: StreamingState = StreamingState.Idle,
    chatError: String? = null,
    connectionBanner: ConnectionBannerUi = ConnectionBannerUi.Hidden,
    onConnectionRetry: () -> Unit = {},
    onConnectionReconnect: () -> Unit = {},
    liveStreamConnection: com.universal.messenger.model.LiveStreamConnectionUi? = null,
    noAgentSelectedState: NoAgentSelectedState? = null,
    onBackClick: () -> Unit = {},
    onAgentClick: () -> Unit = {},
    onOverflowClick: () -> Unit = {},
    onAttachClick: () -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onPickDocument: () -> Unit = {},
    canPickPhoto: Boolean = false,
    canPickDocument: Boolean = false,
    composerEnabled: Boolean = true,
    draftKey: String = "default",
    composerText: String = "",
    onComposerTextChange: (String) -> Unit = {},
    onRemoveAttachment: (InputAttachment) -> Unit = {},
    onSend: (String, List<InputAttachment>, InputCommandChip?) -> Unit = { _, _, _ -> },
    onStopStreaming: () -> Unit = {},
    voiceInput: VoiceInputUiState = VoiceInputUiState(),
    onMicClick: () -> Unit = {},
    onUiAction: (action: String, payload: Map<String, String>) -> Unit = { _, _ -> },
    onRetryMessage: ((Int) -> Unit)? = null,
    onRetryRun: ((Int) -> Unit)? = null,
    onCheckRun: ((Int) -> Unit)? = null,
    onDeleteMessage: ((Int) -> Unit)? = null,
    overlay: @Composable BoxScope.(PaddingValues) -> Unit = {},
    timelineItem: @Composable (content: @Composable () -> Unit) -> Unit = { content -> content() },
    sendCooldown: com.universal.messenger.model.SendCooldownUi? = null,
    composerTextFieldState: TextFieldState? = null,
    voiceStatus: (@Composable () -> Unit)? = null,
    onUserInteraction: () -> Unit = {},
    onReadAloud: ((ChatMessageUi) -> Unit)? = null,
    speakingMessageId: String? = null,
    onStopReading: (() -> Unit)? = null,
    acceptsRichContent: Boolean = false,
    onRichContentAttachment: (InputAttachment) -> Unit = {},
    editingMessage: MessageEditSession? = null,
    onCancelEdit: () -> Unit = {},
    onEditMessage: ((Int) -> Unit)? = null,
    onRegenerate: ((Int) -> Unit)? = null,
    searchEnabled: Boolean = false,
    searchCoversPartialHistory: Boolean = false
) {
    val tokens = LocalAwwalTokens.current
    val inputStreaming = isStreaming || streamingState.isActive()
    val isScrolled by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }
    val lastItemIndex by remember(listState) {
        derivedStateOf { listState.layoutInfo.totalItemsCount.minus(1).coerceAtLeast(0) }
    }
    val hasTimelineContent = timelineItems.isNotEmpty() ||
        runActivity != null ||
        inputStreaming ||
        streamingState is StreamingState.Error ||
        streamingState is StreamingState.Stopped
    val showReturnToBottom by remember(listState, hasTimelineContent) {
        derivedStateOf { hasTimelineContent && listState.canScrollForward }
    }
    var followLatest by remember(listState, draftKey) { mutableStateOf(true) }
    var automaticScrollInProgress by remember(listState, draftKey) { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val linkOpenFailedText = stringResource(R.string.chat_link_open_failed)
    val retryingText = stringResource(R.string.chat_retrying_message)
    fun showChatFeedback(message: String) {
        coroutineScope.launch { snackbarHostState.showSnackbar(message) }
    }

    // T3-F3: ephemeral search state, reset when the agent/session (draftKey) changes.
    var searchActive by rememberSaveable(draftKey) { mutableStateOf(false) }
    val searchFieldState = rememberSaveable(draftKey, saver = TextFieldState.Saver) { TextFieldState() }
    val useDockedSearch = currentWindowAdaptiveInfoV2().windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    // A window-class change swaps the state type, so the bar collapses; the query and match key persist.
    val searchBarState = if (useDockedSearch) rememberSearchBarWithGapState() else rememberContainedSearchBarState()
    var searchResult by remember(draftKey) { mutableStateOf(ConversationSearchResult.Empty) }
    // Saveable: a window-size-class change (rotation to landscape, fold, multi-window) recreates the activity, and
    // the search effect reconciles this key against the fresh result so "n of m" and the highlight come back.
    var currentMatchIndex by rememberSaveable(draftKey) { mutableIntStateOf(-1) }
    var currentMatchKey by rememberSaveable(draftKey, stateSaver = SearchMatchKeySaver) {
        mutableStateOf<SearchMatchKey?>(null)
    }
    val historyItems = remember(timelineItems, runActivity) { timelineItems.withRunActivity(runActivity) }
    val latestHistoryItems by rememberUpdatedState(historyItems)
    val searchIndex = remember { ConversationSearchIndex() }
    val searchLocale = LocalLocale.current.platformLocale
    val youLabel = stringResource(R.string.search_author_you)
    val assistantLabel = stringResource(R.string.search_author_assistant)
    val searchHighlights = remember(searchActive, searchResult, currentMatchIndex) {
        if (searchActive) searchResult.blockHighlights(searchResult.matches.getOrNull(currentMatchIndex)) else emptyMap()
    }

    suspend fun scrollToAbsoluteEnd(animated: Boolean) {
        withFrameNanos { }
        val targetIndex = listState.layoutInfo.totalItemsCount - 1
        if (targetIndex < 0 || !listState.canScrollForward) return

        automaticScrollInProgress = true
        try {
            var target = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
            if (target == null) {
                if (animated) {
                    listState.animateScrollToItem(targetIndex)
                } else {
                    listState.scrollToItem(targetIndex)
                }
                withFrameNanos { }
                target = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
            }
            target?.let { item ->
                val layoutInfo = listState.layoutInfo
                val remaining = (item.offset + item.size) - layoutInfo.viewportEndOffset +
                    layoutInfo.afterContentPadding
                if (remaining > 0) {
                    if (animated) {
                        listState.animateScrollBy(remaining.toFloat())
                    } else {
                        listState.scrollBy(remaining.toFloat())
                    }
                }
            }
            if (listState.canScrollForward) {
                val finalViewport = listState.layoutInfo.viewportSize.height.coerceAtLeast(1)
                if (animated) {
                    listState.animateScrollBy(finalViewport.toFloat())
                } else {
                    listState.scrollBy(finalViewport.toFloat())
                }
            }
        } finally {
            automaticScrollInProgress = false
            if (!listState.canScrollForward) followLatest = true
        }
    }

    LaunchedEffect(chatError, streamingState::class) {
        if (streamingState !is StreamingState.Error) {
            chatError?.takeIf { it.isNotBlank() }?.let { snackbarHostState.showSnackbar(it) }
        }
    }
    LaunchedEffect(listState, draftKey) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (isScrolling, canScrollForward) ->
                if (!automaticScrollInProgress && isScrolling) {
                    followLatest = !canScrollForward
                } else if (!isScrolling && !canScrollForward) {
                    followLatest = true
                }
            }
    }
    LaunchedEffect(draftKey) {
        followLatest = true
        if (hasTimelineContent) scrollToAbsoluteEnd(animated = false)
    }
    LaunchedEffect(listState, draftKey, hasTimelineContent) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            TimelineLayoutSnapshot(
                viewportHeight = info.viewportSize.height,
                totalItems = info.totalItemsCount,
                lastVisibleIndex = last?.index ?: -1,
                lastVisibleBottom = last?.let { it.offset + it.size } ?: 0
            )
        }
            .distinctUntilChanged()
            .conflate()
            .collectLatest {
                delay(100)
                if (
                    followLatest &&
                    !searchActive &&
                    hasTimelineContent &&
                    !automaticScrollInProgress &&
                    !listState.isScrollInProgress &&
                    listState.canScrollForward
                ) {
                    scrollToAbsoluteEnd(animated = false)
                }
            }
    }

    @OptIn(FlowPreview::class)
    LaunchedEffect(searchActive, searchFieldState) {
        if (!searchActive) {
            searchResult = ConversationSearchResult.Empty
            currentMatchIndex = -1
            currentMatchKey = null
            return@LaunchedEffect
        }
        if (searchBarState.currentValue == SearchBarValue.Collapsed && searchFieldState.text.isEmpty()) {
            searchBarState.animateToExpanded()
        }
        snapshotFlow { searchFieldState.text.toString() to latestHistoryItems }
            .debounce(SEARCH_DEBOUNCE_MILLIS)
            .collectLatest { (query, items) ->
                val result = withContext(Dispatchers.Default) {
                    searchConversation(
                        items = items,
                        query = query,
                        locale = searchLocale,
                        index = searchIndex,
                        youLabel = youLabel,
                        assistantLabel = activeAgentName.ifBlank { assistantLabel }
                    )
                }
                val reconciled = reconcileCurrentMatch(currentMatchKey, result, currentMatchIndex)
                searchResult = result
                currentMatchIndex = reconciled
                currentMatchKey = result.matches.getOrNull(reconciled)?.key
            }
    }

    fun goToMatch(index: Int) {
        val match = searchResult.matches.getOrNull(index) ?: return
        currentMatchIndex = index
        currentMatchKey = match.key
        val lazyIndex = chatTimelineLazyIndex(historyItems, match.key.itemId, noAgentSelectedState != null) ?: return
        followLatest = false
        coroutineScope.launch { listState.animateScrollToItem(lazyIndex) }
    }

    fun closeSearch() {
        searchFieldState.clearText()
        searchActive = false
        coroutineScope.launch { searchBarState.animateToCollapsed() }
    }

    // Back priority inside Chat (latest registration wins): edit mode, then collapsed search, then the route.
    BackHandler(enabled = searchActive && searchBarState.currentValue == SearchBarValue.Collapsed) { closeSearch() }

    // T3-F2: Back cancels edit mode before Chat pops (registered after other chat handlers, so it wins).
    BackHandler(enabled = editingMessage != null && !editingMessage.isSubmitting) { onCancelEdit() }

    val currentOnUserInteraction by rememberUpdatedState(onUserInteraction)
    Box(
        modifier = modifier
            .fillMaxSize()
            // Observes (never consumes) every touch-down so voice playback stops on interaction.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    currentOnUserInteraction()
                }
            }
    ) {
        Scaffold(
            topBar = {
                if (searchActive) {
                    ChatSearchTopBar(
                        textFieldState = searchFieldState,
                        searchBarState = searchBarState,
                        useDocked = useDockedSearch,
                        result = searchResult,
                        currentIndex = currentMatchIndex,
                        partialHistory = searchCoversPartialHistory,
                        onClose = ::closeSearch,
                        onPrevious = {
                            goToMatch(nextMatchIndex(currentMatchIndex, searchResult.matches.size, forward = false))
                        },
                        onNext = {
                            goToMatch(nextMatchIndex(currentMatchIndex, searchResult.matches.size, forward = true))
                        },
                        onHitClick = { hit ->
                            goToMatch(searchResult.matches.indexOfFirst { it.key.itemId == hit.itemId })
                            coroutineScope.launch { searchBarState.animateToCollapsed() }
                        },
                        onSearch = {
                            goToMatch(searchResult.matches.lastIndex)
                            coroutineScope.launch { searchBarState.animateToCollapsed() }
                        }
                    )
                } else {
                    ChatHeader(
                        activeAgentName = activeAgentName,
                        isScrolled = isScrolled,
                        agentSubtitle = activeAgentSubtitle,
                        onBackClick = onBackClick,
                        onAgentClick = onAgentClick,
                        onOverflowClick = onOverflowClick,
                        onSearchClick = if (searchEnabled) {
                            { searchActive = true }
                        } else {
                            null
                        }
                    )
                }
            },
            bottomBar = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Bottom bar order (agreed with T3): edit banner → voice status → composer.
                    editingMessage?.let { editing ->
                        EditMessageBanner(editing = editing, onCancel = onCancelEdit)
                    }
                    voiceStatus?.invoke()
                    ChatInputAnchor(
                        placeholder = inputPlaceholder,
                        attachments = attachments,
                        isStreaming = inputStreaming,
                        onAttachClick = onAttachClick,
                        onPickPhoto = onPickPhoto,
                        onPickDocument = onPickDocument,
                        canPickPhoto = canPickPhoto,
                        canPickDocument = canPickDocument,
                        composerEnabled = composerEnabled && editingMessage?.isSubmitting != true,
                        draftKey = draftKey,
                        text = composerText,
                        onTextChange = onComposerTextChange,
                        onRemoveAttachment = onRemoveAttachment,
                        onSendClick = { text, sent, command ->
                            if (editingMessage?.mode == MessageEditMode.LocalUndelivered) showChatFeedback(retryingText)
                            onSend(text, sent, command)
                        },
                        onStopClick = onStopStreaming,
                        voiceInput = voiceInput,
                        onMicClick = onMicClick,
                        commands = commands,
                        completions = commandCompletions,
                        completionReplaceFrom = commandCompletionReplaceFrom,
                        agentName = activeAgentName,
                        sendCooldown = sendCooldown,
                        textFieldState = composerTextFieldState,
                        acceptsRichContent = acceptsRichContent,
                        onRichContentAttachment = onRichContentAttachment
                    )
                }
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            containerColor = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize()
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(modifier = Modifier.fillMaxSize().widthIn(max = 720.dp)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // T6-F3: pinned between the top app bar and the timeline so it is on screen
                        // (and its live region exists) however far the conversation is scrolled.
                        ConnectionStatusBanner(
                            state = connectionBanner,
                            onRetry = onConnectionRetry,
                            onReconnect = onConnectionReconnect,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(
                                start = tokens.spacing.md,
                                top = tokens.spacing.sm,
                                end = tokens.spacing.md
                            )
                        )
                        ChatTimeline(
                            modifier = Modifier.weight(1f),
                            messages = messages,
                            listState = listState,
                            timelineItems = timelineItems,
                            runActivity = runActivity,
                            isRunPolling = runActivity?.phase == com.universal.messenger.model.RunPhaseUi.RECONNECTING &&
                                streamingState.isActive(),
                            streamingState = streamingState,
                            liveStreamConnection = liveStreamConnection,
                            noAgentSelectedState = noAgentSelectedState,
                            onChooseAgent = onAgentClick,
                            onSuggestionClick = { suggestion ->
                                onSend(suggestion, emptyList(), null)
                            },
                            onUiAction = onUiAction,
                            onRetryMessage = onRetryMessage?.let { retry ->
                                { messageId: Int ->
                                    retry(messageId)
                                    showChatFeedback(retryingText)
                                }
                            },
                            onRetryRun = onRetryRun,
                            onCheckRun = onCheckRun,
                            onDeleteMessage = onDeleteMessage,
                            onCopied = { showChatFeedback("Copied to clipboard") },
                            onReadAloud = onReadAloud,
                            speakingMessageId = speakingMessageId,
                            onStopReading = onStopReading,
                            assistantDisplayName = activeAgentName,
                            onLinkOpenFailed = { showChatFeedback(linkOpenFailedText) },
                            onEditMessage = onEditMessage,
                            onRegenerate = onRegenerate,
                            searchHighlights = searchHighlights,
                            timelineItem = timelineItem
                        )
                    }
                    AnimatedVisibility(
                        visible = showReturnToBottom,
                        enter = fadeIn(
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
                        ) + scaleIn(
                            initialScale = 0.92f,
                            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
                        ),
                        exit = fadeOut(
                            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec()
                        ) + scaleOut(
                            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()
                        ),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(tokens.spacing.lg)
                            .testTag(ChatTestTags.ReturnToLatest)
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                followLatest = true
                                coroutineScope.launch {
                                    scrollToAbsoluteEnd(animated = true)
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ) {
                            Icon(
                                imageVector = AwwalIcons.KeyboardArrowDown,
                                contentDescription = "Return to latest message"
                            )
                        }
                    }
                    overlay(innerPadding)
                }
            }
        }
    }
}

/** Saves the current match across activity recreation (T3-F3 edge case: window resize keeps the match). */
internal val SearchMatchKeySaver: Saver<SearchMatchKey?, Any> =
    listSaver(
        save = { key -> if (key == null) emptyList() else listOf(key.itemId, key.blockIndex, key.start) },
        restore = { values ->
            if (values.size != 3) {
                null
            } else {
                SearchMatchKey(values[0] as String, values[1] as Int, values[2] as Int)
            }
        }
    )
