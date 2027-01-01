// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2024 Anoop <xenonnn4w@gmail.com>

package com.ichi2.widget.deckpicker

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.coordinatorlayout.widget.CoordinatorLayout
import com.ichi2.anki.BaseAnkiActivity
import com.ichi2.anki.CommonString
import com.ichi2.anki.common.utils.android.showThemedToast
import com.ichi2.anki.dialogs.DeckSelectionDialog
import com.ichi2.anki.dialogs.DiscardChangesDialog
import com.ichi2.anki.dialogs.registerDeckSelectedHandler
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.startup.ensureStorageIsReady
import com.ichi2.anki.widgets.R
import com.ichi2.anki.withProgress
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.compose.theme.Haptic
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.perform
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.GroupHeading
import com.ichi2.compose.ui.HayakiMenu
import com.ichi2.compose.ui.MenuEntry
import com.ichi2.compose.ui.TonalButton
import com.ichi2.compose.ui.pageBottomInset
import com.ichi2.compose.ui.rememberScrolled
import com.ichi2.compose.ui.scrollingPageEdges
import com.ichi2.compose.ui.segment
import com.ichi2.widget.AppWidgetId.Companion.INVALID_APPWIDGET_ID
import com.ichi2.widget.AppWidgetId.Companion.getAppWidgetId
import com.ichi2.widget.AppWidgetId.Companion.updateWidget
import com.ichi2.widget.DeckListWidgetLivePreview
import com.ichi2.widget.DeckPickerTreeSheet
import com.ichi2.widget.WidgetConfigTitleBar
import kotlin.math.abs
import com.ichi2.anki.common.android.R as CommonR

private const val MAX_DECKS = 5

/** Configures the Deck list shown by a single launcher widget. */
class DeckPickerWidgetConfig : BaseAnkiActivity() {
    private var widgetId = INVALID_APPWIDGET_ID
    private lateinit var preferences: DeckPickerWidgetPreferences
    private var allDecks by mutableStateOf<List<SelectableDeck.Deck>?>(null)
    private var selected by mutableStateOf(emptyList<SelectableDeck.Deck>())
    private var deckStatsById by mutableStateOf<Map<Long, DeckWidgetData>>(emptyMap())
    private var totalDue by mutableStateOf(0)
    private var etaMinutes by mutableStateOf(0)
    private var pickerOpen by mutableStateOf(false)
    private var savedIds = emptyList<Long>()

    override fun onCreate(savedInstanceState: Bundle?) {
        if (showedActivityFailedScreen(savedInstanceState)) return
        super.onCreate(savedInstanceState)
        if (!ensureStorageIsReady()) return
        widgetId = intent.getAppWidgetId()
        if (widgetId == INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        setResult(RESULT_CANCELED, Intent().updateWidget(widgetId))
        enableEdgeToEdge()
        preferences = DeckPickerWidgetPreferences(this)
        savedIds = preferences.getSelectedDeckIdsFromPreferences(widgetId).toList()

        setContentView(
            CoordinatorLayout(this).apply {
                id = CommonR.id.root_layout
                addView(
                    ComposeView(context).apply {
                        setContent {
                            AnkiDroidTheme {
                                BackHandler(onBack = ::close)
                                val decks = allDecks
                                val previewDecks =
                                    selected.map { chosen ->
                                        deckStatsById[chosen.deckId]
                                            ?: DeckWidgetData(
                                                deckId = chosen.deckId,
                                                name = chosen.name.substringAfterLast("::"),
                                                reviewCount = 0,
                                                learnCount = 0,
                                                newCount = 0,
                                                fullName = chosen.name,
                                            )
                                    }
                                DeckListWidgetSetup(
                                    selected = selected,
                                    previewDecks = previewDecks,
                                    totalDue = totalDue,
                                    etaMinutes = etaMinutes,
                                    canAdd = decks != null && selected.size < minOf(MAX_DECKS, decks.size),
                                    atLimit = decks != null && selected.size >= MAX_DECKS && decks.size > MAX_DECKS,
                                    onClose = ::close,
                                    onAdd = { pickerOpen = true },
                                    onRemove = { id -> selected = selected.filterNot { it.deckId == id } },
                                    onMove = ::moveDeck,
                                    onSave = ::save,
                                )
                                if (pickerOpen && decks != null) {
                                    DeckPickerTreeSheet(
                                        allDecks = decks,
                                        selectedIds = selected.map { it.deckId }.toSet(),
                                        maxSelection = MAX_DECKS,
                                        onToggle = ::toggleDeck,
                                        onDismiss = { pickerOpen = false },
                                    )
                                }
                            }
                        }
                    },
                    CoordinatorLayout.LayoutParams(-1, -1),
                )
            },
        )
        registerDeckSelectedHandler { candidate -> addDeck(candidate as? SelectableDeck.Deck) }
        launchCatchingTask {
            withProgress {
                val decks = SelectableDeck.fromCollection(includeFiltered = true, skipEmptyDefault = true)
                if (decks.isEmpty()) {
                    showThemedToast(this@DeckPickerWidgetConfig, CommonString.empty_collection_state_in_widget, false)
                    finish()
                    return@withProgress
                }
                val snapshot = getDeckWidgetSnapshot(decks.map { it.deckId })
                deckStatsById = snapshot.decks.associateBy(DeckWidgetData::deckId)
                totalDue = snapshot.totalDue
                etaMinutes = snapshot.etaMinutes
                val byId = decks.associateBy(SelectableDeck.Deck::deckId)
                savedIds = savedIds.filter { it in byId }
                val restored = savedInstanceState?.getLongArray(STATE_DECKS)?.toList() ?: savedIds
                selected = restored.distinct().mapNotNull(byId::get).take(MAX_DECKS)
                allDecks = decks
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (allDecks != null) outState.putLongArray(STATE_DECKS, selected.map { it.deckId }.toLongArray())
    }

    private fun toggleDeck(deck: SelectableDeck.Deck) {
        if (selected.any { it.deckId == deck.deckId }) {
            selected = selected.filterNot { it.deckId == deck.deckId }
        } else if (selected.size < MAX_DECKS) {
            selected = selected + deck
        }
    }

    private fun addDeck(deck: SelectableDeck.Deck?) {
        if (deck == null || selected.size >= MAX_DECKS) return
        if (selected.any { it.deckId == deck.deckId }) {
            showThemedToast(this, CommonString.deck_already_selected_message, false)
            return
        }
        allDecks?.let { available ->
            if (available.none { it.deckId == deck.deckId }) allDecks = available + deck
        }
        selected = selected + deck
        if (selected.size == MAX_DECKS || selected.size == allDecks?.size) {
            (supportFragmentManager.findFragmentByTag(DeckSelectionDialog.TAG) as? DeckSelectionDialog)?.dismiss()
        }
    }

    private fun moveDeck(
        from: Int,
        to: Int,
    ) {
        if (from == to || from !in selected.indices || to !in selected.indices) return
        selected = selected.toMutableList().apply { add(to, removeAt(from)) }
    }

    private fun close() {
        if (allDecks == null || selected.map { it.deckId } == savedIds) {
            finish()
        } else {
            DiscardChangesDialog.showDialog(this, positiveMethod = ::finish)
        }
    }

    private fun save() {
        preferences.saveSelectedDecks(widgetId, selected.map { it.deckId.toString() })
        DeckPickerWidget.updateWidget(this, widgetId)
        setResult(RESULT_OK, Intent().updateWidget(widgetId))
        finish()
    }

    companion object {
        private const val STATE_DECKS = "widget_selected_decks"
    }
}

@Composable
private fun DeckListWidgetSetup(
    selected: List<SelectableDeck.Deck>,
    previewDecks: List<DeckWidgetData>,
    totalDue: Int,
    etaMinutes: Int,
    canAdd: Boolean,
    atLimit: Boolean,
    onClose: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (Long) -> Unit,
    onMove: (Int, Int) -> Unit,
    onSave: () -> Unit,
) {
    val paper = MaterialTheme.foundation
    val listState = rememberLazyListState()
    val scrolled by rememberScrolled(listState)
    val view = LocalView.current
    var draggedId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    val drop by rememberUpdatedState {
        val from = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == draggedId }
        if (from != null) {
            val center = from.offset + from.size / 2f + dragOffset
            val to =
                listState.layoutInfo.visibleItemsInfo
                    .filter { it.key is Long }
                    .minByOrNull { abs(center - (it.offset + it.size / 2f)) }
            onMove(selected.indexOfFirst { it.deckId == from.key }, selected.indexOfFirst { it.deckId == to?.key })
        }
        view.perform(Haptic.DRAG_END)
        draggedId = null
        dragOffset = 0f
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(paper.colors.background)
            .scrollingPageEdges(),
    ) {
        WidgetConfigTitleBar(
            title = stringResource(R.string.widget_list_title),
            actionLabel = stringResource(CommonString.save),
            actionEnabled = selected.isNotEmpty(),
            scrolled = scrolled,
            onBack = onClose,
            onAction = onSave,
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding =
                PaddingValues(
                    start = paper.spacing.screenMargin,
                    end = paper.spacing.screenMargin,
                    top = 8.dp,
                    bottom = 24.dp + pageBottomInset(),
                ),
        ) {
            item(key = "preview") {
                DeckListWidgetLivePreview(
                    decks = previewDecks,
                    totalDue = totalDue,
                    etaMinutes = etaMinutes,
                    modifier = Modifier.padding(bottom = 20.dp),
                )
            }
            item(key = "lead") {
                Text(
                    stringResource(R.string.widget_config_lead, MAX_DECKS),
                    Modifier.padding(bottom = 12.dp),
                    style = paper.type.body,
                    color = paper.colors.onBackgroundMuted,
                )
                GroupHeading(
                    text = stringResource(R.string.widget_config_chosen, selected.size, MAX_DECKS),
                )
            }
            itemsIndexed(selected, key = { _, deck -> deck.deckId }) { index, deck ->
                val moving = deck.deckId == draggedId
                val name = deck.name.replace("::", " › ")
                Row(
                    Modifier
                        .zIndex(if (moving) 1f else 0f)
                        .graphicsLayer { if (moving) translationY = dragOffset }
                        .segment(isFirst = index == 0, isLast = index == selected.lastIndex)
                        .heightIn(min = paper.spacing.listRow)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ReorderDeck(
                        name = name,
                        canMoveUp = index > 0,
                        canMoveDown = index < selected.lastIndex,
                        onMove = { onMove(index, index + it) },
                        modifier =
                            Modifier.draggable(
                                state = rememberDraggableState { delta -> dragOffset += delta },
                                orientation = Orientation.Vertical,
                                enabled = selected.size > 1,
                                onDragStarted = {
                                    view.perform(Haptic.DRAG_START)
                                    draggedId = deck.deckId
                                    dragOffset = 0f
                                },
                                onDragStopped = { drop() },
                            ),
                    )
                    Text(
                        text = name,
                        modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                        color = paper.colors.onBackground,
                        style = paper.type.rowTitle,
                    )
                    IconButton(
                        onClick = { onRemove(deck.deckId) },
                        modifier = Modifier.size(paper.spacing.touchTarget),
                    ) {
                        Icon(
                            painterResource(CommonR.drawable.symbol_close),
                            stringResource(R.string.widget_config_remove, name),
                            tint = paper.colors.onBackgroundMuted,
                        )
                    }
                }
            }
            if (canAdd) {
                item(key = "add") {
                    Spacer(Modifier.height(12.dp))
                    TonalButton(
                        label = stringResource(R.string.widget_config_add),
                        onClick = onAdd,
                        icon = CommonR.drawable.symbol_add,
                        size = ButtonSize.Small,
                    )
                }
            } else if (atLimit) {
                item(key = "limit") {
                    Text(
                        text = stringResource(R.string.widget_config_limit_reached, MAX_DECKS),
                        modifier = Modifier.padding(top = 12.dp, start = 4.dp, end = 4.dp),
                        style = paper.type.caption,
                        color = paper.colors.onBackgroundMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReorderDeck(
    name: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    modifier: Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val paper = MaterialTheme.foundation
    val moveUp = stringResource(R.string.widget_config_move_up)
    val moveDown = stringResource(R.string.widget_config_move_down)
    Box(modifier) {
        IconButton(
            onClick = { menu = true },
            enabled = canMoveUp || canMoveDown,
            modifier =
                Modifier.size(paper.spacing.touchTarget).semantics {
                    customActions =
                        buildList {
                            if (canMoveUp) {
                                add(
                                    CustomAccessibilityAction(moveUp) {
                                        onMove(-1)
                                        true
                                    },
                                )
                            }
                            if (canMoveDown) {
                                add(
                                    CustomAccessibilityAction(moveDown) {
                                        onMove(1)
                                        true
                                    },
                                )
                            }
                        }
                },
        ) {
            Icon(
                painterResource(R.drawable.symbol_drag_indicator_widget),
                stringResource(R.string.widget_config_reorder, name),
                tint = paper.colors.onBackgroundMuted,
            )
        }
        HayakiMenu(
            expanded = menu,
            onDismiss = { menu = false },
            groups =
                listOf(
                    listOfNotNull(
                        MenuEntry(moveUp) { onMove(-1) }.takeIf { canMoveUp },
                        MenuEntry(moveDown) { onMove(1) }.takeIf { canMoveDown },
                    ),
                ),
        )
    }
}
