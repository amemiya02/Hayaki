// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.browser.CardBrowserViewModel.ChangeMultiSelectMode.SingleSelectCause
import com.ichi2.anki.browser.CardBrowserViewModel.RowSelection
import com.ichi2.anki.browser.CardBrowserViewModel.SearchState
import com.ichi2.anki.browser.search.QuickFilter
import com.ichi2.anki.browser.search.SearchFilters
import com.ichi2.anki.browser.search.SearchRequest
import com.ichi2.anki.browser.search.isInChips
import com.ichi2.anki.browser.search.populateChips
import com.ichi2.anki.browser.search.quickFilters
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.formatCardCount
import com.ichi2.anki.libanki.DeckNameId
import com.ichi2.anki.model.CardsOrNotes
import com.ichi2.anki.ui.internationalization.trCase
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.segmentShape
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.HayakiMenu
import com.ichi2.compose.ui.PageHead
import com.ichi2.compose.ui.Placeholder
import com.ichi2.compose.ui.PrimaryButton
import com.ichi2.compose.ui.SearchField
import com.ichi2.compose.ui.Segments
import com.ichi2.compose.ui.SegmentsSize
import com.ichi2.compose.ui.TonalButton
import com.ichi2.compose.ui.barOverContent
import com.ichi2.compose.ui.dialogs.ActionSheet
import com.ichi2.compose.ui.pageBottomInset
import com.ichi2.compose.ui.rememberPlaceholderVisible
import com.ichi2.compose.ui.scrollingPageEdges
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import com.ichi2.anki.common.android.R as CommonR

internal enum class BrowserSheet { DECKS, STATES, FLAGS, TAGS, SORT, SELECTED_FLAG }

@Composable
internal fun CardBrowserScreen(
    host: CardBrowserFragment,
    embedded: Boolean,
) {
    val vm = host.activityViewModel
    val search = host.searchViewModel
    val context = LocalContext.current
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    val keyboard = LocalSoftwareKeyboardController.current
    val searchOpen by search.isScreenOpenFlow.collectAsState()
    val query by search.searchTextFlow.collectAsState()
    val request by vm.searchRequestFlow.collectAsState()
    val state by vm.renderedSearchState.collectAsState()
    val results by vm.renderedResults.collectAsState()
    val mode by vm.flowOfCardsOrNotes.collectAsState()
    val selection by vm.flowOfMultiSelectModeChanged.collectAsState()
    var selectionRevision by remember { mutableIntStateOf(0) }
    val selectionMode = selection.resultedInMultiSelect
    val selectedCount = remember(selectionMode, selectionRevision) { vm.selectedRowCount() }
    val paneRow by vm.flowOfPaneRow.collectAsState()
    val columns by vm.flowOfActiveColumns.collectAsState()
    val truncated by vm.flowOfIsTruncated.collectAsState()
    val sort by vm.flowOfCurrentSort.collectAsState()
    val listState = rememberLazyListState()
    host.topOfResults.Follow(listState)
    var sheet by rememberSaveable { mutableStateOf<BrowserSheet?>(null) }
    LaunchedEffect(host) { host.sheetRequests.collect { sheet = it } }
    var menu by remember { mutableStateOf(false) }
    var showSelectionActions by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val rowCache =
        remember(results, columns, results.mode) {
            vm.rowCache.also { it.updateScope(results, columns, results.mode) }
        }
    val listedTemplates = remember(results) { ListedTemplates() }
    val showTemplates by remember(listedTemplates) { derivedStateOf { listedTemplates.areSeveral } }
    val flagNames by produceState<Map<Flag, String>>(emptyMap(), host.flagNameRevision.collectAsState().value) {
        value = Flag.queryDisplayNames(context)
    }
    val typedSearch by vm.flowOfTypedSearch.collectAsState()
    val shownSearch by produceState(ShownSearch(request, emptySet(), request.query, request.query), request, typedSearch) {
        val text = vm.submittedText()
        value =
            withCol {
                val chips = request.populateChips()
                ShownSearch(
                    request = chips,
                    quickFilters = chips.quickFilters(),
                    text = text,
                    fieldText = if (text != typedSearch && chips.isInChips()) "" else text,
                )
            }
    }
    val (draftRequest, draftQuickFilters) =
        produceState(SearchRequest(query) to emptySet<QuickFilter>(), query, searchOpen) {
            if (searchOpen) {
                delay(100)
                value = withCol { SearchRequest(query).populateChips().let { it to it.quickFilters() } }
            }
        }.value

    fun closeSearch() {
        keyboard?.hide()
        search.closeBrowserSearch(request)
        if (!selectionMode) host.browserChromeChanged(false)
    }

    fun startSelection(action: () -> Unit) {
        host.browserChromeChanged(true)
        action()
    }

    fun endSelection() {
        vm.endMultiSelectMode(SingleSelectCause.NavigateBack)
        if (!searchOpen) host.browserChromeChanged(false)
    }

    val takesOverBottomNavigation = searchOpen || selectionMode
    // Keep the bottom bar synced if selection or search changes indirectly (e.g. deleting the last row or process restoration).
    LaunchedEffect(takesOverBottomNavigation, host) {
        host.browserChromeChanged(takesOverBottomNavigation)
    }
    DisposableEffect(host) {
        onDispose { host.browserChromeChanged(false) }
    }
    LaunchedEffect(selectionMode) {
        if (!selectionMode) showSelectionActions = false
    }
    var searchBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = searchOpen) { progress ->
        try {
            progress.collect { backEvent -> searchBackProgress = backEvent.progress }
            searchBackProgress = 0f
            closeSearch()
        } catch (_: CancellationException) {
            searchBackProgress = 0f
        }
    }
    BackHandler(enabled = embedded && selectionMode && !searchOpen) {
        endSelection()
    }

    LaunchedEffect(vm) {
        vm.flowOfCardStateChanged.collect {
            rowCache.markStale()
            revision++
        }
    }
    // "in 6m" and "Today" age while Browse stays open and while the app is in the background
    var leftAt by remember { mutableLongStateOf(Long.MAX_VALUE) }
    LifecycleResumeEffect(Unit) {
        if (TimeManager.time.intTimeMS() - leftAt > MILLIS_BEFORE_LABELS_AGE) {
            rowCache.markStale()
            revision++
        }
        val handler = Handler(Looper.getMainLooper())
        val tick =
            object : Runnable {
                override fun run() {
                    rowCache.markStale()
                    revision++
                    handler.postDelayed(this, MILLIS_BEFORE_LABELS_AGE)
                }
            }
        handler.postDelayed(tick, MILLIS_BEFORE_LABELS_AGE)
        onPauseOrDispose {
            handler.removeCallbacks(tick)
            leftAt = TimeManager.time.intTimeMS()
        }
    }
    LaunchedEffect(vm) {
        vm.flowOfSelectedRows.collect { selectionRevision++ }
    }
    LaunchedEffect(vm, listState) {
        vm.flowOfScrollRequest.collect { selection ->
            vm.getPositionOfId(selection.rowId)?.let { listState.scrollToItem(it + 1, -selection.topOffset.coerceAtLeast(0)) }
        }
    }
    LaunchedEffect(request, mode, sort) {
        val shown = Triple(request, mode, sort)
        // Browse is drawn again after another screen has covered it: the list then stays where it was
        val isAnotherList = vm.shownList != null && vm.shownList != shown
        vm.shownList = shown
        if (isAnotherList && !vm.isInMultiSelectMode && vm.cardIdToBeScrolledTo == null) listState.requestScrollToItem(0)
    }

    var previousResults by remember { mutableStateOf<CardBrowserViewModel.RenderedResults?>(null) }
    LaunchedEffect(results) {
        if (results.ids.isNotEmpty()) previousResults = results
    }
    val isSearching = state == SearchState.Searching || state == SearchState.Initializing
    val showSearchingPlaceholders = rememberPlaceholderVisible(loading = isSearching && results.ids.isEmpty(), after = 150.milliseconds)

    var chipsOffsetPx by remember { mutableFloatStateOf(0f) }
    var chipsHeightPx by remember { mutableIntStateOf(0) }
    LaunchedEffect(listState.canScrollBackward) {
        if (!listState.canScrollBackward) chipsOffsetPx = 0f
    }
    val chipsNestedScroll =
        remember(listState) {
            object : NestedScrollConnection {
                override fun onPreScroll(
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    val maxHide = chipsHeightPx.toFloat()
                    if (maxHide <= 0f || (!listState.canScrollForward && !listState.canScrollBackward)) return Offset.Zero
                    val delta = available.y
                    if (delta < 0f && chipsOffsetPx > -maxHide) {
                        val next = (chipsOffsetPx + delta).coerceIn(-maxHide, 0f)
                        val consumed = next - chipsOffsetPx
                        chipsOffsetPx = next
                        return Offset(0f, consumed)
                    }
                    if (delta > 0f && chipsOffsetPx < 0f) {
                        val next = (chipsOffsetPx + delta).coerceIn(-maxHide, 0f)
                        val consumed = next - chipsOffsetPx
                        chipsOffsetPx = next
                        return Offset(0f, consumed)
                    }
                    return Offset.Zero
                }
            }
        }
    val scrolled by remember(listState) { derivedStateOf { listState.canScrollBackward || chipsOffsetPx < 0f } }
    val searchFocus = remember { FocusRequester() }
    var typed by rememberSaveable(searchOpen) { mutableStateOf(false) }
    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            searchFocus.requestFocus()
            keyboard?.show()
        }
    }

    val motion = foundation.motion
    val browseTitle = TR.qtMiscBrowse()
    val insets =
        when {
            vm.isFragmented ->
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .imePadding()
            embedded && !takesOverBottomNavigation ->
                Modifier.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            else -> Modifier.scrollingPageEdges()
        }
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .semantics { paneTitle = browseTitle }
            .then(insets),
    ) {
        val selectedSelection: (CardOrNoteId, Int) -> RowSelection = { id, index ->
            RowSelection(
                id,
                listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == index }
                    ?.offset ?: 0,
            )
        }
        val more: @Composable () -> Unit = {
            Box {
                BrowserIcon(CommonR.drawable.symbol_more_vert, stringResource(R.string.browse_more_actions)) { menu = true }
                HayakiMenu(
                    expanded = menu,
                    onDismiss = { menu = false },
                    // asks the collection, so only while it is open
                    groups = if (menu) host.browserMenu(selectionMode, state, request) else emptyList(),
                )
            }
        }
        val standaloneBack: (() -> Unit)? = if (!embedded && host.showsStandaloneBack()) host::browserBack else null
        val barEndPadding by animateDpAsState(
            if (searchOpen) foundation.spacing.screenMargin else 4.dp,
            motion.timed(Motion.BACK, Motion.Decelerate),
            label = "search bar end",
        )
        val launcherContainer by animateColorAsState(
            if (scrolled) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerHigh,
            motion.state(),
            label = "search field container",
        )

        Column(Modifier.fillMaxSize()) {
            // Pinned 64dp head: crossfades over 150ms between selection bar and search bar so no row moves.
            AnimatedContent(
                targetState = selectionMode && !searchOpen,
                transitionSpec = { fadeIn(motion.state()) togetherWith fadeOut(motion.state()) },
                label = "browse top bar",
            ) { showingSelectionTitle ->
                if (showingSelectionTitle) {
                    BrowserSelectionTitle(selectedCount, scrolled = scrolled, onClose = ::endSelection) {
                        BrowserIcon(R.drawable.symbol_select_all, stringResource(CommonString.card_browser_select_all)) {
                            vm.selectAll()
                        }
                        if (selectedCount > 0) {
                            BrowserIcon(
                                R.drawable.symbol_check_box_outline_blank,
                                stringResource(CommonString.card_browser_select_none),
                            ) {
                                vm.selectNone()
                            }
                        }
                        more()
                    }
                } else {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .barOverContent(scrolled && !searchOpen)
                            .heightIn(min = 64.dp)
                            .padding(start = foundation.spacing.screenMargin, end = barEndPadding, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            if (searchOpen) {
                                SearchField(
                                    query = query,
                                    onQueryChange = {
                                        typed = true
                                        search.updateBrowserDraft(it)
                                    },
                                    prompt = searchHint(mode),
                                    modifier = Modifier.focusRequester(searchFocus),
                                    container = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    onSearch = {
                                        keyboard?.hide()
                                        if (typed) vm.flowOfTypedSearch.value = query
                                        search.submitBrowserSearch(query)
                                    },
                                    onBack = ::closeSearch,
                                )
                            } else {
                                BrowserSearchLauncher(
                                    search = shownSearch.text,
                                    text = shownSearch.fieldText,
                                    mode = mode,
                                    containerColor = launcherContainer,
                                    onBack = standaloneBack,
                                ) {
                                    if (selectionMode) endSelection()
                                    host.openSearch()
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = !searchOpen,
                            enter =
                                fadeIn(motion.timed(100)) +
                                    expandHorizontally(motion.timed(Motion.BACK, Motion.Decelerate)),
                            exit =
                                fadeOut(motion.timed(100, Motion.Accelerate)) +
                                    shrinkHorizontally(motion.timed(Motion.BACK, Motion.Decelerate)),
                        ) {
                            Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                BrowserIcon(
                                    CommonR.drawable.symbol_add,
                                    stringResource(CommonString.menu_add_note),
                                    onClick = host::addNote,
                                )
                                more()
                            }
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = searchOpen,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    fadeIn(motion.timed(Motion.BACK, Motion.Decelerate)) togetherWith
                        fadeOut(motion.timed(Motion.STATE, Motion.Accelerate))
                },
                label = "browse content",
            ) { isSearchPage ->
                if (isSearchPage) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (motion.enabled && searchBackProgress > 0f) {
                                    alpha = 1f - searchBackProgress * 0.5f
                                    translationY = searchBackProgress * 16.dp.toPx()
                                }
                            },
                    ) {
                        BrowserSearchBody(
                            filters = draftRequest.filters,
                            quickFilters = draftQuickFilters,
                            flagNames = flagNames,
                            search = search,
                            onChip = { sheet = it },
                            onQuickFilter = host::toggleQuickFilter,
                            onSaved = {
                                keyboard?.hide()
                                search.submitBrowserSearch(it.query)
                            },
                            onRecent = { recentRequest ->
                                keyboard?.hide()
                                search.closeBrowserSearch(recentRequest)
                                search.submitCurrentSearch(recentRequest)
                            },
                            onManage = host::showSavedSearches,
                            onManual = host::openSearchManual,
                        )
                    }
                } else {
                    val listBottomPadding =
                        when {
                            selectionMode -> foundation.spacing.screenMargin
                            embedded -> 24.dp
                            else -> pageBottomInset() + 24.dp
                        }
                    Column(Modifier.fillMaxSize()) {
                        // Collapsible 48dp chip strip under the pinned search bar.
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clipToBounds()
                                .layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    chipsHeightPx = placeable.height
                                    val clampedOffset = chipsOffsetPx.coerceIn(-placeable.height.toFloat(), 0f)
                                    val visibleHeight = (placeable.height + clampedOffset).roundToInt().coerceAtLeast(0)
                                    layout(placeable.width, visibleHeight) {
                                        if (visibleHeight > 0) {
                                            placeable.placeRelative(0, clampedOffset.roundToInt())
                                        }
                                    }
                                },
                        ) {
                            BrowserChips(
                                filters = shownSearch.request.filters,
                                quickFilters = shownSearch.quickFilters,
                                flagNames = flagNames,
                                onClick = { sheet = it },
                                onQuickFilter = {
                                    if (selectionMode) endSelection()
                                    host.toggleQuickFilter(it)
                                },
                                mode = mode,
                                onMode = {
                                    if (mode != it) {
                                        if (selectionMode) endSelection()
                                        vm.setCardsOrNotes(it)
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = foundation.spacing.screenMargin),
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            LazyColumn(
                                state = listState,
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .nestedScroll(chipsNestedScroll)
                                        .nestedScroll(rememberNestedScrollInteropConnection()),
                                contentPadding = PaddingValues(bottom = listBottomPadding),
                            ) {
                                val noResults = !isSearching && results.search != null && results.ids.isEmpty()
                                // item 0 is the count and sort line so result positions stay at index + 1
                                item {
                                    if (!noResults) BrowserResultSummary(state, sort, onSort = { sheet = BrowserSheet.SORT })
                                }
                                if (noResults) {
                                    item {
                                        BrowserNoResults(
                                            results = results,
                                            onSearch = {
                                                if (selectionMode) endSelection()
                                                search.submitCurrentSearch(it)
                                            },
                                            onAddNote = host::addNote,
                                        )
                                    }
                                } else if (isSearching && results.ids.isEmpty()) {
                                    val stale = previousResults
                                    if (showSearchingPlaceholders) {
                                        items(SEARCH_PLACEHOLDER_COUNT) { index ->
                                            BrowserPlaceholderRow(
                                                isFirst = index == 0,
                                                isLast = index == SEARCH_PLACEHOLDER_COUNT - 1,
                                            )
                                        }
                                    } else if (stale != null) {
                                        items(
                                            count = stale.ids.size,
                                            key = { "stale:${stale.mode}:${stale.ids[it].cardOrNoteId}" },
                                        ) { index ->
                                            val id = stale.ids[index]
                                            BrowserResult(
                                                row = rowCache.peek(id),
                                                flagNames = flagNames,
                                                isFirst = index == 0,
                                                isLast = index == stale.ids.lastIndex,
                                                isSelected = false,
                                                isInSelection = false,
                                                isInPane = id == paneRow,
                                                showTemplate = showTemplates,
                                                truncated = truncated,
                                                fontScale = vm.rowFontScale,
                                                onClick = {},
                                                onLongClick = {},
                                                onRightClick = {},
                                                modifier = Modifier.graphicsLayer { alpha = 0.6f },
                                            )
                                        }
                                    }
                                } else {
                                    items(
                                        count = results.ids.size,
                                        key = { "${results.mode}:${results.ids[it].cardOrNoteId}" },
                                    ) { index ->
                                        val id = results.ids[index]
                                        val row by produceState(rowCache.peek(id), id, results, columns, revision) {
                                            value =
                                                rowCache.getFresh(id)
                                                    ?: loadBrowserResultRow(id, results.mode, vm.showMediaFilenames, columns)?.also {
                                                        rowCache.put(id, it)
                                                    }
                                                    ?: value
                                            value?.let { listedTemplates.add(it.template) }
                                        }
                                        BrowserResult(
                                            row = row,
                                            flagNames = flagNames,
                                            isFirst = index == 0,
                                            isLast = index == results.ids.lastIndex,
                                            isSelected =
                                                remember(id, selectionMode, selectionRevision) {
                                                    selectionMode && id in vm.selectedRows
                                                },
                                            isInSelection = selectionMode,
                                            isInPane = id == paneRow,
                                            showTemplate = showTemplates,
                                            truncated = truncated,
                                            fontScale = vm.rowFontScale,
                                            onClick = {
                                                if (selectionMode && selectedCount == 1 && id in vm.selectedRows && !searchOpen) {
                                                    host.browserChromeChanged(false)
                                                }
                                                vm.onTap(selectedSelection(id, index + 1))
                                            },
                                            onLongClick = { startSelection { vm.handleRowLongPress(selectedSelection(id, index + 1)) } },
                                            onRightClick = { startSelection { vm.handleRightClick(selectedSelection(id, index + 1)) } },
                                        )
                                    }
                                }
                            }
                            BrowserScrollbar(listState, results.ids.size, Modifier.align(Alignment.CenterEnd))
                        }
                        AnimatedVisibility(
                            visible = selectionMode,
                            enter = fadeIn(motion.state()),
                            exit = if (embedded) ExitTransition.None else fadeOut(motion.state()),
                        ) {
                            BrowserSelectionBar(
                                enabled = selectedCount > 0,
                                actions =
                                    host.selectionShortcuts(
                                        onFlag = { sheet = BrowserSheet.SELECTED_FLAG },
                                        onMore = { showSelectionActions = true },
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }

    if (selectionMode && selectedCount > 0 && showSelectionActions) {
        val countResource = if (mode == CardsOrNotes.CARDS) R.plurals.browse_selection_cards else R.plurals.browse_selection_notes
        ActionSheet(
            title = pluralStringResource(countResource, selectedCount, selectedCount),
            groups = host.selectionActions(selectedCount),
            onDismissRequest = { showSelectionActions = false },
        )
    }

    sheet?.let { active ->
        val current = if (searchOpen) draftRequest else shownSearch.request
        BrowserChoiceSheet(
            sheet = active,
            filters = current.filters,
            flagNames = flagNames,
            vm = vm,
            onDismiss = { sheet = null },
            onApply = { filters, close ->
                if (close) sheet = null
                val updated = current.copy(filters = filters)
                if (searchOpen) {
                    host.replaceSearchDraft(updated)
                } else {
                    if (selectionMode && updated != current) endSelection()
                    search.submitCurrentSearch(updated)
                }
            },
            onFlag = {
                host.updateFlagForSelectedRows(it)
                sheet = null
            },
            onRenameFlags = {
                sheet = null
                host.renameFlags()
            },
        )
    }
}

/** The submitted search, as the results page shows it */
private class ShownSearch(
    /** With the terms of the chips taken out of the query */
    val request: SearchRequest,
    val quickFilters: Set<QuickFilter>,
    val text: String,
    /** [text] as the search field shows it: blank while the chips say all of it, unless it was typed */
    val fieldText: String,
)

/** The bar while rows are selected: as tall as the search bar, with its buttons in the same places */
@Composable
private fun BrowserSelectionTitle(
    count: Int,
    scrolled: Boolean,
    onClose: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    Row(
        Modifier
            .fillMaxWidth()
            .barOverContent(scrolled)
            .heightIn(min = 64.dp)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrowserIcon(
            CommonR.drawable.symbol_close,
            stringResource(CommonString.dialog_cancel),
            tint = foundation.colors.onBackground,
            onClick = onClose,
        )
        Text(
            stringResource(R.string.browse_selected_count, count),
            modifier =
                Modifier.weight(1f).padding(horizontal = 4.dp).semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
            style = foundation.type.summary,
            color = foundation.colors.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

/** Why the search has no results, and a button for each part of it which can be taken out */
@Composable
private fun BrowserNoResults(
    results: CardBrowserViewModel.RenderedResults,
    onSearch: (SearchRequest) -> Unit,
    onAddNote: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val (search, isCollectionEmpty) =
        produceState<Pair<SearchRequest, Boolean>?>(null, results) {
            value = results.search?.let { withCol { it.populateChips() to isEmpty } }
        }.value ?: return
    val decks = search.filters.decks
    val withoutDecks = search.copyFilters { it.copy(decks = emptyList()) }
    val ofCards = results.mode == CardsOrNotes.CARDS
    // the Engine's texts ask for "yes" to be about Notes
    val ofNotes = if (ofCards) "no" else "yes"
    val title =
        when {
            isCollectionEmpty -> TR.browsingEmptyCollectionTitle(ofNotes)
            withoutDecks.isEmpty && decks.isNotEmpty() ->
                stringResource(
                    if (ofCards) R.string.browse_no_cards_in_deck else R.string.browse_no_notes_in_deck,
                    decks.map { it.path() }.joinToString(stringResource(CommonString.spoken_separator)),
                )
            else -> TR.browsingEmptyNoMatchTitle(ofNotes)
        }
    PageHead(
        icon = CommonR.drawable.symbol_search,
        title = title,
        modifier = Modifier.fillMaxWidth().padding(horizontal = foundation.spacing.screenMargin),
        actions = {
            if (isCollectionEmpty) {
                PrimaryButton(
                    label = stringResource(CommonString.menu_add_note),
                    onClick = onAddNote,
                    size = ButtonSize.Large,
                )
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (decks.isNotEmpty()) {
                        TonalButton(
                            label = stringResource(CommonString.card_browser_search_all_decks),
                            onClick = { onSearch(withoutDecks) },
                        )
                    }
                    if (!withoutDecks.isEmpty) {
                        TonalButton(
                            label = TR.browsingEmptyClearSearch(),
                            onClick = { onSearch(SearchRequest("", SearchFilters.partial(decks = decks))) },
                        )
                    }
                }
            }
        },
    )
}

private fun DeckNameId.path() = name.replace("::", " › ")

/** How many results there are and the column they are sorted by: the sort part is one button */
@Composable
private fun BrowserResultSummary(
    state: SearchState,
    sort: SortChangeNotification?,
    onSort: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    if (state is SearchState.Searching || state is SearchState.Initializing) {
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = foundation.spacing.touchTarget)
                .padding(start = 32.dp, end = foundation.spacing.screenMargin),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                stringResource(R.string.browse_searching),
                color = colors.onBackgroundMuted,
                style = foundation.type.body,
            )
        }
        return
    }
    if (state !is SearchState.Completed) return

    val ordering = sort as? SortChangeNotification.CollectionOrdering
    val sortLabel = stringResource(R.string.browse_sort)
    val countContent: @Composable () -> Unit = {
        Text(
            state.formatCardCount(LocalResources.current),
            color = colors.onBackgroundMuted,
            style = foundation.type.body.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val separatorContent: @Composable () -> Unit = {
        Text("·", Modifier.clearAndSetSemantics {}, color = colors.onBackgroundMuted, style = foundation.type.body)
    }
    val sortContent: @Composable () -> Unit = {
        if (sort != null) {
            Row(
                modifier =
                    Modifier
                        .clip(foundation.shapes.small)
                        .clickable(onClickLabel = sortLabel, role = Role.Button, onClick = onSort)
                        .heightIn(min = foundation.spacing.touchTarget)
                        .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    if (ordering != null) {
                        stringResource(R.string.browse_sorted_by, ordering.columnLabel)
                    } else {
                        stringResource(CommonString.card_browser_order_no_sorting_title)
                    },
                    color = colors.onBackground,
                    style = foundation.type.button,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    painterResource(
                        when (ordering?.reverse) {
                            true -> R.drawable.symbol_arrow_downward_alt
                            false -> R.drawable.symbol_arrow_upward_alt
                            null -> R.drawable.symbol_arrow_drop_down
                        },
                    ),
                    contentDescription =
                        when (ordering?.reverse) {
                            true -> stringResource(CommonString.sort_pill_a11y_descending)
                            false -> stringResource(CommonString.sort_pill_a11y_ascending)
                            null -> null
                        },
                    modifier = Modifier.size(16.dp),
                    tint = colors.onBackground,
                )
            }
        }
    }

    Layout(
        contents = listOf(countContent, separatorContent, sortContent),
        modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = foundation.spacing.screenMargin),
    ) { (counts, seps, sorts), constraints ->
        val gap = 4.dp.roundToPx()
        val minHeight = foundation.spacing.touchTarget.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val count = counts.single().measure(loose)
        val sortButton = sorts.firstOrNull()?.measure(loose)
        val sep = seps.single().measure(loose)
        if (sortButton == null) {
            val h = maxOf(minHeight, count.height)
            layout(constraints.maxWidth, h) {
                count.placeRelative(0, (h - count.height) / 2)
            }
        } else if (count.width + gap + sep.width + gap + sortButton.width <= constraints.maxWidth) {
            val h = maxOf(minHeight, count.height, sortButton.height)
            layout(constraints.maxWidth, h) {
                count.placeRelative(0, (h - count.height) / 2)
                sep.placeRelative(count.width + gap, (h - sep.height) / 2)
                sortButton.placeRelative(count.width + gap + sep.width + gap, (h - sortButton.height) / 2)
            }
        } else {
            // When the two do not fit on one line, the separator goes and the sort goes under the count.
            val topPad = 4.dp.roundToPx()
            val h = topPad + count.height + sortButton.height
            layout(constraints.maxWidth, h) {
                count.placeRelative(0, topPad)
                sortButton.placeRelative(0, topPad + count.height)
            }
        }
    }
}

@Composable
private fun BrowserPlaceholderRow(
    isFirst: Boolean,
    isLast: Boolean,
) {
    val foundation = MaterialTheme.foundation
    val shape = segmentShape(isFirst, isLast)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = foundation.spacing.screenMargin)
            .padding(top = if (isFirst) 0.dp else 2.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        Placeholder(120.dp, 12.dp)
        Placeholder(200.dp, 10.dp)
    }
}

/**
 * Cards or Notes
 *
 * @param asChip as tall as the chips it sits beside
 */
@Composable
internal fun BrowserModeSwitch(
    mode: CardsOrNotes,
    modifier: Modifier = Modifier,
    asChip: Boolean = false,
    onMode: (CardsOrNotes) -> Unit,
) {
    val modes = listOf(CardsOrNotes.CARDS, CardsOrNotes.NOTES)
    Segments(
        title = trCase().toggleCardsNotes(),
        options = listOf(stringResource(R.string.browse_mode_cards), stringResource(R.string.browse_mode_notes)),
        selected = modes.indexOf(mode),
        onSelect = { onMode(modes[it]) },
        modifier = modifier,
        size = if (asChip) SegmentsSize.Compact else SegmentsSize.Regular,
    )
}

/**
 * The search's filters as Material 3 chips, in one row which scrolls sideways inside [contentPadding].
 *
 * First the Deck, by its path: the search above does not repeat what a chip says. Then the
 * [quick filters][QuickFilter], each on while the search holds its term, and the other filters which
 * open a list of choices: one with a choice is selected and names it.
 *
 * @param mode the results' Cards and Notes switch, which starts the row. Null on the search page, where
 * there are no results yet.
 */
@Composable
internal fun BrowserChips(
    filters: SearchFilters,
    quickFilters: Set<QuickFilter>,
    flagNames: Map<Flag, String>,
    onClick: (BrowserSheet) -> Unit,
    onQuickFilter: (QuickFilter) -> Unit,
    modifier: Modifier = Modifier,
    mode: CardsOrNotes? = null,
    onMode: (CardsOrNotes) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(),
) {
    @Composable
    fun choices(
        value: List<String>,
        label: String,
        sheet: BrowserSheet,
        overflow: TextOverflow = TextOverflow.Ellipsis,
        showsCheck: Boolean = true,
    ) {
        val separator = stringResource(CommonString.spoken_separator)
        val text = value.firstOrNull()?.let { first -> if (value.size == 1) first else "$first +${value.size - 1}" } ?: label
        BrowserChip(
            text = text,
            description = (listOf(label) + value).joinToString(separator),
            selected = value.isNotEmpty(),
            opensChoices = true,
            overflow = overflow,
            showsCheck = showsCheck,
            onClick = { onClick(sheet) },
        )
    }

    BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        val margins = LocalLayoutDirection.current.let { contentPadding.calculateStartPadding(it) + contentPadding.calculateEndPadding(it) }
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(contentPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // both ends of a Deck's path tell it from other Decks: the first Deck and its own name
            ModeAndDeck(
                width = this@BoxWithConstraints.maxWidth - margins,
                mode = { if (mode != null) BrowserModeSwitch(mode, asChip = true, onMode = onMode) },
                deck = { showsCheck ->
                    choices(filters.decks.map { it.path() }, TR.decksDeck(), BrowserSheet.DECKS, TextOverflow.MiddleEllipsis, showsCheck)
                },
            )
            QuickFilter.entries.forEach { filter ->
                BrowserChip(
                    text = filter.label(),
                    selected = filter in quickFilters,
                    onClick = { onQuickFilter(filter) },
                )
            }
            // the states with a chip of their own show there
            val otherStates = filters.cardStates.filter { it !in QuickFilter.states }
            choices(otherStates.sortedBy { it.code }.map { it.label }, stringResource(R.string.browse_card_state), BrowserSheet.STATES)
            choices(filters.flags.sortedBy { it.code }.mapNotNull(flagNames::get), TR.browsingSidebarFlags(), BrowserSheet.FLAGS)
            choices(filters.tags, stringResource(CommonString.card_details_tags), BrowserSheet.TAGS)
        }
    }
}

/**
 * The switch, if any, and the Deck chip, which is cut to end within [width] so that both are on screen without scrolling.
 *
 * Where that leaves too little of the Deck's path, the chip gives up its check: the Deck's name says that it is on.
 */
@Composable
private fun ModeAndDeck(
    width: Dp,
    mode: @Composable () -> Unit,
    deck: @Composable (showsCheck: Boolean) -> Unit,
) {
    val textSize = MaterialTheme.foundation.type.button.fontSize
    SubcomposeLayout { _ ->
        val switch = subcompose("mode", mode).firstOrNull()?.measure(Constraints())
        val start = if (switch != null) switch.width + 8.dp.roundToPx() else 0
        val room = width.roundToPx() - start
        // a letter of each end of the path and the dots between them
        val shortestLabel = textSize.toPx() * 3
        val fitsWithCheck = room >= (CHIP_FRAME_WIDTH + FilterChipDefaults.IconSize).toPx() + shortestLabel
        // with very large text not even that fits: then the chip runs on past the edge, as those after it do
        val fits = room >= CHIP_FRAME_WIDTH.toPx() + shortestLabel
        val chip =
            subcompose("deck") { deck(fitsWithCheck || !fits) }
                .single()
                .measure(Constraints(maxWidth = if (fits) room else Constraints.Infinity))
        val height = maxOf(switch?.height ?: 0, chip.height)
        layout(start + chip.width, height) {
            switch?.placeRelative(0, (height - switch.height) / 2)
            chip.placeRelative(start, (height - chip.height) / 2)
        }
    }
}

@Composable
private fun QuickFilter.label(): String =
    when (this) {
        QuickFilter.DueToday -> stringResource(R.string.browse_filter_due_today)
        QuickFilter.Flagged -> stringResource(R.string.browse_filter_flagged)
        QuickFilter.AddedToday -> stringResource(R.string.browse_filter_added_today)
        QuickFilter.New, QuickFilter.Learning, QuickFilter.Suspended -> checkNotNull(state).label
    }

@Composable
private fun BrowserChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    description: String = text,
    opensChoices: Boolean = false,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    showsCheck: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text,
                style = MaterialTheme.foundation.type.button,
                maxLines = 1,
                overflow = overflow,
                modifier = Modifier.widthIn(max = CHIP_LABEL_MAX_WIDTH),
            )
        },
        modifier = if (opensChoices) Modifier.semantics { contentDescription = description } else Modifier,
        leadingIcon =
            if (selected && showsCheck) {
                { Icon(painterResource(CommonR.drawable.symbol_check), null, Modifier.size(FilterChipDefaults.IconSize)) }
            } else {
                null
            },
        trailingIcon =
            if (opensChoices) {
                { Icon(painterResource(R.drawable.symbol_arrow_drop_down), null, Modifier.size(FilterChipDefaults.IconSize)) }
            } else {
                null
            },
    )
}

/** Labels are to the minute at best, so a shorter absence leaves them true */
private const val MILLIS_BEFORE_LABELS_AGE = 60_000L

/** A chip's label is cut at this width, so one long choice never hides the chips after it */
private val CHIP_LABEL_MAX_WIDTH = 160.dp

/** What a chip which opens a list needs beside its label: its padding and its arrow */
private val CHIP_FRAME_WIDTH = 50.dp

private const val SEARCH_PLACEHOLDER_COUNT = 8

@Composable
internal fun BrowserIcon(
    icon: Int,
    description: String,
    tint: Color = MaterialTheme.foundation.colors.onBackgroundMuted,
    onClick: () -> Unit,
) {
    IconButton(modifier = Modifier.size(MaterialTheme.foundation.spacing.touchTarget), onClick = onClick) {
        Icon(painterResource(icon), description, tint = tint)
    }
}
