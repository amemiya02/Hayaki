// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import android.os.Handler
import android.os.Looper
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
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
import com.ichi2.anki.browser.search.populateChips
import com.ichi2.anki.browser.search.quickFilters
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.formatCardCount
import com.ichi2.anki.model.CardsOrNotes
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
    val (displayRequest, quickFilters) =
        produceState(request to emptySet<QuickFilter>(), request) {
            value = withCol { request.populateChips().let { it to it.quickFilters() } }
        }.value
    val submittedText by produceState(request.query, request) {
        value = if (request.isEmpty) "" else withCol { request.toSearchString() }.getOrNull()?.value ?: request.query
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
                onSubmit = {
                    keyboard?.hide()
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
            val toolbar: @Composable () -> Unit = {
                Row(
                    modifier =
                        Modifier.fillMaxWidth().padding(
                            start = foundation.spacing.screenMargin,
                            end = foundation.spacing.screenMargin,
                            top = 8.dp,
                            bottom = 12.dp,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selectionMode) {
                        BrowserIcon(CommonR.drawable.symbol_close, stringResource(CommonString.dialog_cancel), ::endSelection)
                    } else if (!embedded && host.showsStandaloneBack()) {
                        BrowserIcon(
                            CommonR.drawable.symbol_arrow_back,
                            stringResource(CommonString.dialog_cancel),
                            host::browserBack,
                        )
                    }
                    Text(
                        if (selectionMode) {
                            stringResource(R.string.browse_selected_count, selectedCount)
                        } else {
                            TR.qtMiscBrowse()
                        },
                        modifier =
                            Modifier.weight(1f).semantics {
                                heading()
                                if (selectionMode) liveRegion = LiveRegionMode.Polite
                            },
                        style = if (selectionMode) foundation.type.pageTitle else foundation.type.screenTitle,
                        color = colors.onBackground,
                    )
                    if (selectionMode) {
                        BrowserIcon(R.drawable.symbol_select_all, stringResource(CommonString.card_browser_select_all)) {
                            vm.selectAll()
                        }
                    }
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
            }
            Column(Modifier.fillMaxSize()) {
                if (selectionMode) toolbar()
                Box(Modifier.weight(1f)) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().nestedScroll(rememberNestedScrollInteropConnection()),
                        contentPadding = PaddingValues(bottom = if (selectionMode) 0.dp else 88.dp),
                    ) {
                        item {
                            if (!selectionMode) toolbar()
                            BrowserSearchLauncher(
                                text = submittedText,
                                mode = mode,
                                modifier = Modifier.padding(horizontal = foundation.spacing.screenMargin),
                            ) {
                                if (selectionMode) endSelection()
                                host.openSearch()
                            }
                            // the chips scroll edge to edge, starting on the screen margin
                            BrowserChips(
                                filters = displayRequest.filters,
                                quickFilters = quickFilters,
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
                            BrowserResultSummary(
                                state = state,
                                sort = sort,
                                modifier = Modifier.padding(horizontal = foundation.spacing.screenMargin),
                            )
                        }
                        if (state is SearchState.Completed && results.ids.isEmpty()) {
                            item {
                                Column(Modifier.fillMaxWidth().padding(horizontal = foundation.spacing.screenMargin, vertical = 20.dp)) {
                                    Text(
                                        stringResource(
                                            if (mode ==
                                                CardsOrNotes.CARDS
                                            ) {
                                                R.string.browse_no_cards
                                            } else {
                                                R.string.browse_no_notes
                                            },
                                        ),
                                        style = foundation.type.rowTitle,
                                        color = colors.onBackground,
                                    )
                                    if (request.query.isNotBlank() || request.filters.activeFilters.isNotEmpty()) {
                                        TextButton(onClick = { search.submitCurrentSearch(SearchRequest("")) }) {
                                            Text(stringResource(R.string.browse_clear), style = foundation.type.button)
                                        }
                                    }
                                }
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
            if (!selectionMode) {
                FloatingActionButton(
                    onClick = host::addNote,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).size(foundation.spacing.addButton),
                    shape = foundation.shapes.addButton,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(painterResource(CommonR.drawable.symbol_add), stringResource(CommonString.menu_add_note))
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
        val current = if (searchOpen) draftRequest else displayRequest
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

/** How many results there are, and the column they are sorted by */
@Composable
private fun BrowserResultSummary(
    state: SearchState,
    sort: SortChangeNotification?,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    // on a narrow screen the sort wraps under the count
    FlowRow(
        // the same inset as the text of the rows below
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp).heightIn(min = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (state is SearchState.Completed) {
            Text(
                state.formatCardCount(LocalResources.current),
                color = colors.onBackgroundMuted,
                style = foundation.type.body,
            )
            (sort as? SortChangeNotification.CollectionOrdering)?.let { ordering ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("·", Modifier.clearAndSetSemantics {}, color = colors.onBackgroundMuted, style = foundation.type.body)
                    Text(
                        stringResource(R.string.browse_sorted_by, ordering.columnLabel),
                        modifier = Modifier.weight(1f, fill = false),
                        color = colors.onBackgroundMuted,
                        style = foundation.type.body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        painterResource(if (ordering.reverse) R.drawable.symbol_arrow_downward_alt else R.drawable.symbol_arrow_upward_alt),
                        contentDescription =
                            stringResource(
                                if (ordering.reverse) CommonString.sort_pill_a11y_descending else CommonString.sort_pill_a11y_ascending,
                            ),
                        modifier = Modifier.size(16.dp),
                        tint = colors.onBackgroundMuted,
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
 * First the [quick filters][QuickFilter], each on while the search holds its term. Then the filters
 * which open a list of choices: one with a choice is selected and names it, and a Deck goes by its own
 * name, as the search above already shows its path.
 *
 * @param mode the results' Cards and Notes switch, which starts the row, with Sort after Deck. Null on
 * the search page, where there are no results yet.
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
    ) {
        val separator = stringResource(CommonString.spoken_separator)
        val text = value.firstOrNull()?.let { first -> if (value.size == 1) first else "$first +${value.size - 1}" } ?: label
        BrowserChip(
            text = text,
            description = (listOf(label) + value).joinToString(separator),
            selected = value.isNotEmpty(),
            opensChoices = true,
            onClick = { onClick(sheet) },
        )
    }

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .horizontalScroll(rememberScrollState())
                .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mode != null) BrowserModeSwitch(mode, asChip = true, onMode = onMode)
        QuickFilter.entries.forEach { filter ->
            BrowserChip(
                text = filter.label(),
                selected = filter in quickFilters,
                onClick = { onQuickFilter(filter) },
            )
        }
        choices(filters.decks.map { it.name.substringAfterLast("::") }, TR.decksDeck(), BrowserSheet.DECKS)
        if (mode != null) choices(emptyList(), stringResource(R.string.browse_sort), BrowserSheet.SORT)
        // the states with a chip of their own show there
        val otherStates = filters.cardStates.filter { it !in QuickFilter.states }
        choices(otherStates.sortedBy { it.code }.map { it.label }, stringResource(R.string.browse_card_state), BrowserSheet.STATES)
        choices(filters.flags.sortedBy { it.code }.mapNotNull(flagNames::get), TR.browsingSidebarFlags(), BrowserSheet.FLAGS)
        choices(filters.tags, stringResource(CommonString.card_details_tags), BrowserSheet.TAGS)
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
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text,
                style = MaterialTheme.foundation.type.button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = CHIP_LABEL_MAX_WIDTH),
            )
        },
        modifier = if (opensChoices) Modifier.semantics { contentDescription = description } else Modifier,
        leadingIcon =
            if (selected) {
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
