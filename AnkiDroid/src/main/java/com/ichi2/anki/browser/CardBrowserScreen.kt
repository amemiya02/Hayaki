// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import com.ichi2.anki.preferences.ScreenTitleBar
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.dialogs.ActionSheet
import kotlinx.coroutines.delay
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
    var sheet by rememberSaveable { mutableStateOf<BrowserSheet?>(null) }
    LaunchedEffect(host) { host.sheetRequests.collect { sheet = it } }
    var menu by remember { mutableStateOf(false) }
    var showSelectionActions by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val rowCache =
        remember(results, columns, revision) {
            object : LruCache<CardOrNoteId, BrowserResultRow>(256 * 1024) {
                override fun sizeOf(
                    key: CardOrNoteId,
                    value: BrowserResultRow,
                ): Int = value.size
            }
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
    }

    fun endSelection() = vm.endMultiSelectMode(SingleSelectCause.NavigateBack)

    val takesOverBottomNavigation = searchOpen || selectionMode
    DisposableEffect(takesOverBottomNavigation, host) {
        host.browserChromeChanged(takesOverBottomNavigation)
        onDispose {
            if (takesOverBottomNavigation) host.browserChromeChanged(false)
        }
    }
    LaunchedEffect(selectionMode) {
        if (!selectionMode) showSelectionActions = false
    }
    BackHandler(enabled = searchOpen || (embedded && selectionMode)) {
        if (searchOpen) closeSearch() else endSelection()
    }

    LaunchedEffect(vm) {
        vm.flowOfCardStateChanged.collect { revision++ }
    }
    // "in 6m" and "Today" age while Browse stays open and while the app is in the background
    var leftAt by remember { mutableLongStateOf(Long.MAX_VALUE) }
    LifecycleResumeEffect(Unit) {
        if (TimeManager.time.intTimeMS() - leftAt > MILLIS_BEFORE_LABELS_AGE) revision++
        val handler = Handler(Looper.getMainLooper())
        val tick =
            object : Runnable {
                override fun run() {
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

    val insets =
        when {
            vm.isFragmented ->
                Modifier.windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
            embedded && !takesOverBottomNavigation ->
                Modifier.windowInsetsPadding(
                    WindowInsets.statusBars.union(WindowInsets.displayCutout),
                )
            else -> Modifier.windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
        }
    Box(Modifier.fillMaxSize().background(colors.background).then(insets)) {
        if (searchOpen) {
            BrowserSearchPage(
                text = query,
                mode = mode,
                filters = draftRequest.filters,
                quickFilters = draftQuickFilters,
                flagNames = flagNames,
                search = search,
                onClose = ::closeSearch,
                onChip = { sheet = it },
                onQuickFilter = host::toggleQuickFilter,
                onSubmit = { typed ->
                    keyboard?.hide()
                    if (typed) vm.flowOfTypedSearch.value = query
                    search.submitBrowserSearch(query)
                },
                onSaved = {
                    keyboard?.hide()
                    search.submitBrowserSearch(it.query)
                },
                onRecent = { request ->
                    keyboard?.hide()
                    search.closeBrowserSearch(request)
                    search.submitCurrentSearch(request)
                },
                onManage = host::showSavedSearches,
                onManual = host::openSearchManual,
            )
        } else {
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
                    if (menu) {
                        BrowserMenu(
                            expanded = true,
                            onDismiss = { menu = false },
                            entries = host.browserMenu(selectionMode, state, request),
                        )
                    }
                }
            }
            // the bar stays above the list, so that selecting a row moves nothing
            Column(Modifier.fillMaxSize()) {
                if (selectionMode) {
                    BrowserSelectionTitle(selectedCount, onClose = ::endSelection) {
                        BrowserIcon(R.drawable.symbol_select_all, stringResource(CommonString.card_browser_select_all)) {
                            vm.selectAll()
                        }
                        more()
                    }
                } else {
                    ScreenTitleBar(
                        title = TR.qtMiscBrowse(),
                        onBack = if (!embedded && host.showsStandaloneBack()) host::browserBack else null,
                    ) {
                        Row {
                            BrowserIcon(CommonR.drawable.symbol_add, stringResource(CommonString.menu_add_note), host::addNote)
                            more()
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().nestedScroll(rememberNestedScrollInteropConnection()),
                        contentPadding = PaddingValues(bottom = foundation.spacing.screenMargin),
                    ) {
                        val noResults = results.search != null && results.ids.isEmpty()
                        // one item: positions in the list are those of the rows, plus one
                        item {
                            BrowserSearchLauncher(
                                search = shownSearch.text,
                                text = shownSearch.fieldText,
                                mode = mode,
                                modifier = Modifier.padding(horizontal = foundation.spacing.screenMargin),
                            ) {
                                if (selectionMode) endSelection()
                                host.openSearch()
                            }
                            // the chips scroll edge to edge, starting on the screen margin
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
                            if (!noResults) BrowserResultSummary(state, sort, onSort = { sheet = BrowserSheet.SORT })
                        }
                        if (noResults) {
                            item {
                                BrowserNoResults(
                                    results,
                                    onSearch = {
                                        if (selectionMode) endSelection()
                                        search.submitCurrentSearch(it)
                                    },
                                )
                            }
                        }
                        items(
                            count = results.ids.size,
                            key = { "${results.mode}:${results.ids[it].cardOrNoteId}" },
                        ) { index ->
                            val id = results.ids[index]
                            val row by produceState(rowCache.get(id), id, rowCache) {
                                value =
                                    rowCache.get(id)
                                        ?: loadBrowserResultRow(id, results.mode, vm.showMediaFilenames, columns)?.also {
                                            rowCache.put(id, it)
                                        }
                                value?.let { listedTemplates.add(it.template) }
                            }
                            BrowserResult(
                                row = row,
                                flagNames = flagNames,
                                isFirst = index == 0,
                                isLast = index == results.ids.lastIndex,
                                isSelected = remember(id, selectionMode, selectionRevision) { selectionMode && id in vm.selectedRows },
                                isInSelection = selectionMode,
                                isInPane = id == paneRow,
                                showTemplate = showTemplates,
                                truncated = truncated,
                                fontScale = vm.rowFontScale,
                                onClick = { vm.onTap(selectedSelection(id, index + 1)) },
                                onLongClick = { vm.handleRowLongPress(selectedSelection(id, index + 1)) },
                                onRightClick = { vm.handleRightClick(selectedSelection(id, index + 1)) },
                            )
                        }
                    }
                    BrowserScrollbar(listState, results.ids.size, Modifier.align(Alignment.CenterEnd))
                }
                if (selectionMode) {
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
            onApply = { filters ->
                sheet = null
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

/** The bar while rows are selected: as tall as [ScreenTitleBar], with its buttons in the same places */
@Composable
private fun BrowserSelectionTitle(
    count: Int,
    onClose: () -> Unit,
    actions: @Composable () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BrowserIcon(CommonR.drawable.symbol_close, stringResource(CommonString.dialog_cancel), onClose)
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
    Column(
        Modifier.fillMaxWidth().padding(horizontal = foundation.spacing.screenMargin, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            when {
                isCollectionEmpty -> TR.browsingEmptyCollectionTitle(ofNotes)
                withoutDecks.isEmpty && decks.isNotEmpty() ->
                    stringResource(
                        if (ofCards) R.string.browse_no_cards_in_deck else R.string.browse_no_notes_in_deck,
                        decks.map { it.path() }.joinToString(stringResource(CommonString.spoken_separator)),
                    )
                else -> TR.browsingEmptyNoMatchTitle(ofNotes)
            },
            style = foundation.type.rowTitle,
            color = foundation.colors.onBackground,
        )
        if (!isCollectionEmpty) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (decks.isNotEmpty()) {
                    BrowserTonalButton(stringResource(CommonString.card_browser_search_all_decks)) { onSearch(withoutDecks) }
                }
                if (!withoutDecks.isEmpty) {
                    BrowserTonalButton(TR.browsingEmptyClearSearch()) {
                        onSearch(SearchRequest("", SearchFilters.partial(decks = decks)))
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserTonalButton(
    text: String,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    FilledTonalButton(onClick, Modifier.heightIn(min = foundation.spacing.secondaryButton), shape = foundation.shapes.button) {
        Text(text, style = foundation.type.button)
    }
}

private fun DeckNameId.path() = name.replace("::", " › ")

/** How many results there are and the column they are sorted by: a button to sort them differently */
@Composable
private fun BrowserResultSummary(
    state: SearchState,
    sort: SortChangeNotification?,
    onSort: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    // until there is a count to read out, a button here would have no name
    val button =
        if (state is SearchState.Completed) {
            Modifier.clickable(onClickLabel = stringResource(R.string.browse_sort), role = Role.Button, onClick = onSort)
        } else {
            Modifier
        }
    // on a narrow screen the sort wraps under the count
    FlowRow(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .clip(foundation.shapes.medium)
                .then(button)
                .heightIn(min = foundation.spacing.touchTarget)
                // the same inset as the text of the rows below
                .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.Center,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (state is SearchState.Completed) {
            Text(
                state.formatCardCount(LocalResources.current),
                color = colors.onBackgroundMuted,
                style = foundation.type.body,
            )
            if (sort != null) {
                val ordering = sort as? SortChangeNotification.CollectionOrdering
                Text("·", Modifier.clearAndSetSemantics {}, color = colors.onBackgroundMuted, style = foundation.type.body)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (ordering != null) {
                            stringResource(R.string.browse_sorted_by, ordering.columnLabel)
                        } else {
                            stringResource(CommonString.card_browser_order_no_sorting_title)
                        },
                        modifier = Modifier.weight(1f, fill = false),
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
        } else if (state == SearchState.Searching || state == SearchState.Initializing) {
            LinearProgressIndicator(
                modifier = Modifier.size(width = 54.dp, height = 2.dp),
                color = colors.progressFill,
                trackColor = colors.progressTrack,
            )
        }
    }
}

/**
 * Cards or Notes: Material 3's segmented button
 *
 * @param asChip as tall as the chips it sits beside
 */
@Composable
internal fun BrowserModeSwitch(
    mode: CardsOrNotes,
    asChip: Boolean = false,
    onMode: (CardsOrNotes) -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val options = listOf(CardsOrNotes.CARDS to R.string.browse_mode_cards, CardsOrNotes.NOTES to R.string.browse_mode_notes)
    SingleChoiceSegmentedButtonRow {
        options.forEachIndexed { index, (option, label) ->
            SegmentedButton(
                selected = mode == option,
                onClick = { onMode(option) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                modifier = if (asChip) Modifier.heightIn(min = FilterChipDefaults.Height) else Modifier,
                contentPadding = if (asChip) PaddingValues(horizontal = 12.dp) else SegmentedButtonDefaults.ContentPadding,
                label = {
                    Text(
                        stringResource(label),
                        // the buttons share their least width, at which Chinese and Japanese could break anywhere
                        modifier = Modifier.width(IntrinsicSize.Max),
                        style = foundation.type.button,
                        maxLines = 1,
                    )
                },
            )
        }
    }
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

    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 4.dp)) {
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
                { Icon(painterResource(R.drawable.symbol_check), null, Modifier.size(FilterChipDefaults.IconSize)) }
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

/** Lays the content out [horizontal] wider on each side, over its parent's padding */
internal fun Modifier.bleed(horizontal: Dp): Modifier =
    layout { measurable, constraints ->
        if (!constraints.hasBoundedWidth) {
            val placeable = measurable.measure(constraints)
            return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
        val extra = horizontal.roundToPx()
        val wider = constraints.copy(minWidth = constraints.minWidth + extra * 2, maxWidth = constraints.maxWidth + extra * 2)
        val placeable = measurable.measure(wider)
        layout(placeable.width - extra * 2, placeable.height) { placeable.place(-extra, 0) }
    }

@Composable
internal fun BrowserIcon(
    icon: Int,
    description: String,
    onClick: () -> Unit,
) {
    IconButton(modifier = Modifier.size(MaterialTheme.foundation.spacing.touchTarget), onClick = onClick) {
        Icon(painterResource(icon), description, tint = MaterialTheme.foundation.colors.onBackground)
    }
}

internal data class BrowserMenuEntry(
    val label: String,
    val action: () -> Unit,
)

@Composable
private fun BrowserMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    entries: List<BrowserMenuEntry>,
) {
    val foundation = MaterialTheme.foundation
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = foundation.shapes.button,
        shadowElevation = 0.dp,
        containerColor = foundation.colors.background,
    ) {
        entries.forEach { item ->
            DropdownMenuItem(
                text = { Text(item.label, style = foundation.type.body, color = foundation.colors.onBackground) },
                onClick = {
                    onDismiss()
                    item.action()
                },
            )
        }
    }
}
