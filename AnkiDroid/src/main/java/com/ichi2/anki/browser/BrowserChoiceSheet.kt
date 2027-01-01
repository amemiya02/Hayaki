// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import anki.search.BrowserColumns.Sorting
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.browser.search.CardState
import com.ichi2.anki.browser.search.SearchFilters
import com.ichi2.anki.deckpicker.DeckFilters
import com.ichi2.anki.dialogs.tags.TagPickerSheet
import com.ichi2.anki.dialogs.tags.TagPickerState
import com.ichi2.anki.dialogs.tags.TagsList
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.DeckNameId
import com.ichi2.anki.libanki.sched.DeckNode
import com.ichi2.anki.model.CardsOrNotes
import com.ichi2.anki.model.SortType
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.TextAction
import com.ichi2.compose.ui.dialogs.DialogAction
import com.ichi2.compose.ui.dialogs.DialogActionStyle
import com.ichi2.compose.ui.dialogs.DialogActions
import com.ichi2.compose.ui.segment
import com.ichi2.compose.ui.sheets.Choice
import com.ichi2.compose.ui.sheets.ChoiceSheet
import com.ichi2.compose.ui.sheets.FoundationSheet
import com.ichi2.compose.ui.sheets.PickerItem
import com.ichi2.compose.ui.sheets.PickerSheet

@Composable
internal fun BrowserChoiceSheet(
    sheet: BrowserSheet,
    filters: SearchFilters,
    flagNames: Map<Flag, String>,
    vm: CardBrowserViewModel,
    onApply: (SearchFilters, close: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onFlag: (Flag) -> Unit,
    onRenameFlags: () -> Unit,
) {
    when (sheet) {
        BrowserSheet.STATES ->
            BrowserStateSheet(
                filters = filters,
                onApply = { onApply(it, false) },
                onDismiss = onDismiss,
            )
        BrowserSheet.FLAGS ->
            BrowserFlagFilterSheet(
                filters = filters,
                flagNames = flagNames,
                onApply = { onApply(it, false) },
                onRenameFlags = onRenameFlags,
                onDismiss = onDismiss,
            )
        BrowserSheet.SELECTED_FLAG ->
            BrowserSelectedFlagSheet(
                flagNames = flagNames,
                vm = vm,
                onFlag = onFlag,
                onDismiss = onDismiss,
            )
        BrowserSheet.SORT ->
            BrowserSortSheet(
                vm = vm,
                onDismiss = onDismiss,
            )
        BrowserSheet.DECKS ->
            BrowserDecksSheet(
                filters = filters,
                onApply = { onApply(it, true) },
                onDismiss = onDismiss,
            )
        BrowserSheet.TAGS ->
            BrowserTagsSheet(
                filters = filters,
                onApply = { onApply(it, true) },
                onDismiss = onDismiss,
            )
    }
}

@Composable
private fun BrowserStateSheet(
    filters: SearchFilters,
    onApply: (SearchFilters) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(filters.cardStates) { mutableStateOf(filters.cardStates) }
    ChoiceSheet(
        title = stringResource(R.string.browse_card_state),
        several = true,
        headingEnd =
            if (selected.isNotEmpty()) {
                {
                    TextAction(
                        label = stringResource(R.string.browse_clear),
                        onClick = {
                            selected = emptyList()
                            onApply(filters.copy(cardStates = emptyList()))
                        },
                    )
                }
            } else {
                null
            },
        groups =
            listOf(
                CardState.entries.map { state ->
                    val checked = state in selected
                    Choice(
                        label = state.label,
                        selected = checked,
                        onClick = {
                            val updated = CardState.entries.filter { it in (if (checked) selected - state else selected + state) }
                            selected = updated
                            onApply(filters.copy(cardStates = updated))
                        },
                    )
                },
            ),
        onDismiss = onDismiss,
    )
}

@Composable
private fun BrowserFlagFilterSheet(
    filters: SearchFilters,
    flagNames: Map<Flag, String>,
    onApply: (SearchFilters) -> Unit,
    onRenameFlags: () -> Unit,
    onDismiss: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    var selected by remember(filters.flags) { mutableStateOf(filters.flags) }
    val flags = Flag.entries.mapNotNull { flag -> flagNames[flag]?.let { flag to it } }
    FoundationSheet(
        title = TR.browsingSidebarFlags(),
        onDismiss = onDismiss,
        headingEnd =
            if (selected.isNotEmpty()) {
                {
                    TextAction(
                        label = stringResource(R.string.browse_clear),
                        onClick = {
                            selected = emptyList()
                            onApply(filters.copy(flags = emptyList()))
                        },
                    )
                }
            } else {
                null
            },
    ) {
        itemsIndexed(flags) { index, (flag, label) ->
            val checked = flag in selected
            val interactions = remember { MutableInteractionSource() }
            Row(
                Modifier
                    .segment(isFirst = index == 0, isLast = index == flags.lastIndex, interactions = interactions)
                    .clickable(interactionSource = interactions, role = Role.Checkbox) {
                        val updated = Flag.entries.filter { it in (if (checked) selected - flag else selected + flag) }
                        selected = updated
                        onApply(filters.copy(flags = updated))
                    }.semantics { toggleableState = ToggleableState(checked) }
                    .heightIn(min = foundation.spacing.settingsRow)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked, onCheckedChange = null)
                FlagMark(flag)
                Text(label, Modifier.weight(1f), style = foundation.type.rowTitle, color = foundation.colors.onBackground)
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
        item {
            val interactions = remember { MutableInteractionSource() }
            Row(
                Modifier
                    .segment(isFirst = true, isLast = true, interactions = interactions)
                    .clickable(interactionSource = interactions, role = Role.Button, onClick = onRenameFlags)
                    .heightIn(min = foundation.spacing.settingsRow)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(R.drawable.symbol_edit),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = foundation.colors.onBackgroundMuted,
                )
                Text(
                    stringResource(CommonString.rename_flag),
                    Modifier.weight(1f),
                    style = foundation.type.rowTitle,
                    color = foundation.colors.onBackground,
                )
            }
        }
    }
}

@Composable
private fun BrowserSelectedFlagSheet(
    flagNames: Map<Flag, String>,
    vm: CardBrowserViewModel,
    onFlag: (Flag) -> Unit,
    onDismiss: () -> Unit,
) {
    val sharedFlag by produceState<Flag?>(null, vm) { value = vm.sharedFlagOfSelectedCards() }
    ChoiceSheet(
        title = TR.browsingSidebarFlags(),
        several = false,
        groups =
            listOf(
                Flag.entries.mapNotNull { flag ->
                    flagNames[flag]?.let { label ->
                        Choice(
                            label = label,
                            selected = flag == sharedFlag,
                            mark = { FlagMark(flag) },
                            onClick = { onFlag(flag) },
                        )
                    }
                },
            ),
        onDismiss = onDismiss,
    )
}

@Composable
private fun BrowserSortSheet(
    vm: CardBrowserViewModel,
    onDismiss: () -> Unit,
) {
    val mode = vm.cardsOrNotes
    val sortNotification by vm.flowOfCurrentSort.collectAsState()
    val loaded by produceState<SortType?>(null, mode, sortNotification) { value = SortType.build(mode) }
    var active by remember(loaded) { mutableStateOf(loaded) }
    val sortable = vm.sortableColumns(mode)
    val motion = MaterialTheme.foundation.motion
    val currentOrdering = active as? SortType.CollectionOrdering
    ChoiceSheet(
        title = stringResource(R.string.browse_sort),
        several = false,
        groups =
            listOf(
                sortable.map { (key, label) ->
                    val isCurrent = currentOrdering?.key == key
                    Choice(
                        label = label,
                        selected = isCurrent,
                        closes = !isCurrent,
                        end =
                            if (isCurrent) {
                                {
                                    val reverse = currentOrdering.reverse
                                    val direction =
                                        stringResource(
                                            if (reverse) {
                                                CommonString.sort_pill_a11y_descending
                                            } else {
                                                CommonString.sort_pill_a11y_ascending
                                            },
                                        )
                                    val flipAction =
                                        stringResource(
                                            if (reverse) {
                                                R.string.browse_sort_change_to_ascending
                                            } else {
                                                R.string.browse_sort_change_to_descending
                                            },
                                        )
                                    val rotation by animateFloatAsState(
                                        targetValue = if (reverse) 180f else 0f,
                                        animationSpec = motion.expand(),
                                        label = "sort direction",
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.semantics { stateDescription = flipAction },
                                    ) {
                                        Text(direction)
                                        Icon(
                                            painterResource(R.drawable.symbol_arrow_upward_alt),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = rotation },
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                        onClick = {
                            val next =
                                if (isCurrent) {
                                    currentOrdering.copy(reverse = !currentOrdering.reverse)
                                } else {
                                    SortType.CollectionOrdering(key, currentOrdering?.reverse ?: false)
                                }
                            active = next
                            vm.setSortType(next)
                        },
                    )
                },
                listOf(
                    Choice(
                        label = stringResource(CommonString.card_browser_order_no_sorting_title),
                        selected = active == SortType.NoOrdering,
                        onClick = {
                            active = SortType.NoOrdering
                            vm.setSortType(SortType.NoOrdering)
                        },
                    ),
                ),
            ),
        onDismiss = onDismiss,
    )
}

@Composable
private fun BrowserDecksSheet(
    filters: SearchFilters,
    onApply: (SearchFilters) -> Unit,
    onDismiss: () -> Unit,
) {
    val tree by produceState<DeckNode?>(null) { value = withCol { sched.deckDueTree() } }
    var query by rememberSaveable { mutableStateOf("") }
    var toggled by rememberSaveable { mutableStateOf(longArrayOf()) }
    var selectedIds by rememberSaveable(filters.decks) {
        mutableStateOf(filters.decks.map { it.id }.toLongArray())
    }
    val deckFilters = DeckFilters.create(query)
    val items =
        remember(tree, query, toggled, selectedIds) {
            tree?.let { root ->
                buildList {
                    fun addBelow(
                        parent: DeckNode,
                        level: Int,
                    ) {
                        for (deck in parent.children) {
                            val isOpen = !deck.collapsed xor (deck.did in toggled)
                            if (deckFilters.accept(deck.fullDeckName)) {
                                val path = deck.fullDeckName.substringBeforeLast("::", missingDelimiterValue = "")
                                add(
                                    PickerItem(
                                        key = deck.did,
                                        name = deck.lastDeckNameComponent,
                                        level = if (deckFilters.isActive()) 0 else level,
                                        path = path.replace("::", " › ").takeIf { deckFilters.isActive() && it.isNotEmpty() },
                                        expanded = isOpen.takeIf { !deckFilters.isActive() && deck.children.isNotEmpty() },
                                        checked = ToggleableState(deck.did in selectedIds),
                                    ),
                                )
                            }
                            when {
                                deckFilters.isActive() -> addBelow(deck, 0)
                                isOpen -> addBelow(deck, level + 1)
                            }
                        }
                    }
                    addBelow(root, 0)
                }
            }
        }
    PickerSheet(
        title = TR.actionsDecks(),
        onDismiss = onDismiss,
        query = query,
        onQueryChange = { query = it },
        prompt = stringResource(CommonString.deck_picker_dialog_filter_decks),
        items = items,
        noMatch = stringResource(CommonString.deck_picker_no_match),
        onChoose = { item ->
            val id = item.key as DeckId
            selectedIds = if (id in selectedIds) selectedIds.filterNot { it == id }.toLongArray() else selectedIds + id
        },
        onExpand = { item ->
            val id = item.key as DeckId
            toggled = if (id in toggled) toggled.filterNot { it == id }.toLongArray() else toggled + id
        },
        footer = {
            DialogActions(
                listOf(
                    DialogAction(stringResource(CommonString.dialog_cancel), onDismiss),
                    DialogAction(
                        stringResource(CommonString.dialog_confirm),
                        {
                            val root = tree
                            val chosen =
                                selectedIds.toList().mapNotNull { id ->
                                    root?.find(id)?.let { DeckNameId(it.fullDeckName, id) }
                                        ?: filters.decks.firstOrNull { it.id == id }
                                }
                            onApply(filters.copy(decks = chosen))
                        },
                        DialogActionStyle.Filled,
                    ),
                ),
            )
        },
    )
}

@Composable
private fun BrowserTagsSheet(
    filters: SearchFilters,
    onApply: (SearchFilters) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    val state by produceState<TagPickerState?>(null, filters.tags) {
        val all = withCol { tags.all() }
        val list = TagsList(allTags = (all + filters.tags).distinct(), checkedTags = filters.tags)
        value = TagPickerState(list).also { if (query.text.isNotEmpty()) it.filter(query.text) }
    }
    TagPickerSheet(
        title = stringResource(CommonString.card_details_tags),
        onDismiss = onDismiss,
        state = state,
        query = query,
        onQueryChange = { proposed ->
            val changed = proposed.text != query.text
            query = proposed
            if (changed) state?.filter(proposed.text)
        },
        prompt = stringResource(CommonString.filter_tags),
        confirmLabel = stringResource(CommonString.dialog_confirm),
        onConfirm = {
            val current = state ?: return@TagPickerSheet
            onApply(filters.copy(tags = current.tags.copyOfCheckedTagList()))
        },
    )
}

@Composable
private fun FlagMark(flag: Flag) {
    Icon(
        painterResource(if (flag == Flag.NONE) R.drawable.symbol_flag else R.drawable.symbol_flag_red),
        contentDescription = null,
        modifier = Modifier.size(20.dp),
        tint = MaterialTheme.foundation.colors.flag(flag),
    )
}

internal fun CardBrowserViewModel.sortableColumns(mode: CardsOrNotes) =
    allColumns
        .filter {
            val sorting = if (mode == CardsOrNotes.CARDS) it.sortingCards else it.sortingNotes
            sorting != Sorting.SORTING_NONE
        }.sortedBy { it.getLabel(mode) }
        .sortedBy { column ->
            activeColumns.indexOfFirst { it.ankiColumnKey == column.key }.takeIf { it >= 0 } ?: Int.MAX_VALUE
        }.map { BrowserColumnKey.from(it) to it.getLabel(mode) }
