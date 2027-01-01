// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.widget

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.withStyledAttributes
import com.ichi2.anki.CommonString
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.widgets.R
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.ButtonSize
import com.ichi2.compose.ui.PrimaryButton
import com.ichi2.compose.ui.barOverContent
import com.ichi2.compose.ui.sheets.PickerItem
import com.ichi2.compose.ui.sheets.PickerSheet
import com.ichi2.widget.deckpicker.DeckWidgetData
import java.text.NumberFormat
import com.ichi2.anki.common.android.R as CommonR

// matches the `black` value of the `signalAppearance` enum in foundation.xml
private const val SIGNAL_APPEARANCE_BLACK = 2

internal fun shouldShowWidgetPreviewBorder(context: Context): Boolean {
    var isBlack = false
    context.withStyledAttributes(attrs = CommonR.styleable.HayakiSignals) {
        isBlack = getInt(CommonR.styleable.HayakiSignals_signalAppearance, -1) == SIGNAL_APPEARANCE_BLACK
    }
    return isBlack
}

/** 64dp top bar matching ScreenTitleBar with a primary action button on the trailing side. */
@Composable
internal fun WidgetConfigTitleBar(
    title: String,
    actionLabel: String,
    actionEnabled: Boolean,
    scrolled: Boolean,
    onBack: () -> Unit,
    onAction: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .barOverContent(scrolled)
                .heightIn(min = 64.dp)
                .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(foundation.spacing.touchTarget),
        ) {
            Icon(
                painterResource(CommonR.drawable.symbol_arrow_back),
                contentDescription = stringResource(R.string.widget_config_back),
                tint = foundation.colors.onBackground,
            )
        }
        Text(
            text = title,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
            style = foundation.type.summary,
            color = foundation.colors.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        PrimaryButton(
            label = actionLabel,
            onClick = onAction,
            size = ButtonSize.Small,
            enabled = actionEnabled,
        )
    }
}

/** Live visual preview of the Deck list widget in its Ink & Signal layout. */
@Composable
internal fun DeckListWidgetLivePreview(
    decks: List<DeckWidgetData>,
    totalDue: Int,
    etaMinutes: Int,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val previewLabel = stringResource(R.string.widget_preview_label)
    val remainingText =
        when {
            decks.isEmpty() -> stringResource(R.string.widget_choose_decks)
            totalDue == 0 -> stringResource(R.string.widget_all_done)
            etaMinutes > 0 -> pluralStringResource(R.plurals.widget_remaining_with_eta, totalDue, totalDue, etaMinutes)
            else -> pluralStringResource(R.plurals.widget_remaining_cards, totalDue, totalDue)
        }
    val formatter = remember { NumberFormat.getIntegerInstance() }
    val context = LocalContext.current
    val showBorder = remember(context) { shouldShowWidgetPreviewBorder(context) }
    Box(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = previewLabel },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 349.dp).fillMaxWidth(),
            shape = foundation.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = if (showBorder) BorderStroke(1.dp, foundation.colors.outline) else null,
        ) {
            Column(Modifier.padding(12.dp)) {
                if (decks.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 96.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.widget_choose_decks),
                            style = foundation.type.groupHeading,
                            color = foundation.colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.widget_tap_to_open),
                            style = foundation.type.caption,
                            color = foundation.colors.onBackgroundMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.widget_today_heading),
                                style = foundation.type.groupHeading,
                                color = foundation.colors.onBackground,
                                maxLines = 1,
                            )
                            Text(
                                text = remainingText,
                                style = foundation.type.caption,
                                color = foundation.colors.onBackgroundMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            painterResource(R.drawable.symbol_refresh_widget),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = foundation.colors.onBackgroundMuted,
                        )
                    }
                    decks.take(3).forEach { deck ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = deck.name,
                                modifier = Modifier.weight(1f),
                                style = foundation.type.groupHeading,
                                color = foundation.colors.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(8.dp))
                            if (deck.total == 0) {
                                Icon(
                                    painterResource(CommonR.drawable.symbol_check),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                    tint = foundation.colors.onBackgroundMuted,
                                )
                            } else {
                                PreviewCountCell(formatter.format(deck.newCount), deck.newCount, foundation.colors.countNew)
                                PreviewCountCell(formatter.format(deck.learnCount), deck.learnCount, foundation.colors.countLearning)
                                PreviewCountCell(formatter.format(deck.reviewCount), deck.reviewCount, foundation.colors.countDue)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewCountCell(
    text: String,
    count: Int,
    signalColor: androidx.compose.ui.graphics.Color,
) {
    val foundation = MaterialTheme.foundation
    Text(
        text = text,
        modifier = Modifier.width(36.dp),
        textAlign = TextAlign.End,
        style = foundation.type.count.copy(fontWeight = if (count == 0) FontWeight.Normal else FontWeight.Medium),
        color = if (count == 0) foundation.colors.onBackgroundMuted else signalColor,
        maxLines = 1,
    )
}

/** Live visual preview of the One Deck (Card Analysis) 2x2 widget. */
@Composable
internal fun OneDeckWidgetLivePreview(
    deck: DeckWidgetData?,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val previewLabel = stringResource(R.string.widget_preview_label)
    val formatter = remember { NumberFormat.getIntegerInstance() }
    val context = LocalContext.current
    val showBorder = remember(context) { shouldShowWidgetPreviewBorder(context) }
    Box(
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = previewLabel },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 175.dp, max = 220.dp),
            shape = foundation.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = if (showBorder) BorderStroke(1.dp, foundation.colors.outline) else null,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = 175.dp).padding(12.dp),
                verticalArrangement = if (deck == null) Arrangement.Center else Arrangement.SpaceBetween,
            ) {
                if (deck == null) {
                    Text(
                        text = stringResource(CommonString.select_deck_title),
                        style = foundation.type.groupHeading,
                        color = foundation.colors.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.widget_tap_to_open),
                        style = foundation.type.caption,
                        color = foundation.colors.onBackgroundMuted,
                        maxLines = 2,
                    )
                } else {
                    Text(
                        text = deck.fullName.replace("::", " › "),
                        style = foundation.type.groupHeading,
                        color = foundation.colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        OneDeckPreviewRow(
                            count = deck.newCount,
                            formatted = formatter.format(deck.newCount),
                            label = stringResource(R.string.widget_count_new),
                            signalColor = foundation.colors.countNew,
                        )
                        OneDeckPreviewRow(
                            count = deck.learnCount,
                            formatted = formatter.format(deck.learnCount),
                            label = stringResource(R.string.widget_count_learning),
                            signalColor = foundation.colors.countLearning,
                        )
                        OneDeckPreviewRow(
                            count = deck.reviewCount,
                            formatted = formatter.format(deck.reviewCount),
                            label = stringResource(R.string.widget_count_due),
                            signalColor = foundation.colors.countDue,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    PreviewSegmentedBar(deck)
                }
            }
        }
    }
}

@Composable
private fun OneDeckPreviewRow(
    count: Int,
    formatted: String,
    label: String,
    signalColor: androidx.compose.ui.graphics.Color,
) {
    val foundation = MaterialTheme.foundation
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = formatted,
            modifier = Modifier.width(40.dp),
            style = foundation.type.deckName.copy(fontWeight = if (count == 0) FontWeight.Normal else FontWeight.Medium),
            color = if (count == 0) foundation.colors.onBackgroundMuted else signalColor,
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = foundation.type.caption,
            color = foundation.colors.onBackgroundMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PreviewSegmentedBar(deck: DeckWidgetData) {
    val foundation = MaterialTheme.foundation
    val segments =
        listOf(
            deck.newCount to foundation.colors.countNew,
            deck.learnCount to foundation.colors.countLearning,
            deck.reviewCount to foundation.colors.countDue,
        ).filter { it.first > 0 }
    if (segments.isEmpty()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(foundation.colors.progressTrack),
        )
        return
    }
    Row(
        Modifier.fillMaxWidth().height(6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        segments.forEach { (count, color) ->
            Box(
                Modifier
                    .weight(count.toFloat())
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

/**
 * Hierarchical multi-select Deck picker backed by kit [PickerSheet].
 *
 * - Explains why remaining rows are disabled when [maxSelection] is reached.
 * - Expands ancestor Decks automatically whenever a subdeck is already selected or newly selected.
 */
@Composable
internal fun DeckPickerTreeSheet(
    allDecks: List<SelectableDeck.Deck>,
    selectedIds: Set<Long>,
    maxSelection: Int,
    onToggle: (SelectableDeck.Deck) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val byName = remember(allDecks) { allDecks.associateBy(SelectableDeck.Deck::name) }
    val byId = remember(allDecks) { allDecks.associateBy(SelectableDeck.Deck::deckId) }
    val childrenByParent =
        remember(allDecks) {
            val map = linkedMapOf<Long?, MutableList<SelectableDeck.Deck>>()
            allDecks.forEach { deck ->
                val parentName = deck.name.substringBeforeLast("::", missingDelimiterValue = "")
                val parentId = if (parentName.isEmpty()) null else byName[parentName]?.deckId
                map.getOrPut(parentId) { mutableListOf() }.add(deck)
            }
            map
        }

    fun ancestorsOf(deck: SelectableDeck.Deck): List<Long> {
        val parts = deck.name.split("::")
        if (parts.size <= 1) return emptyList()
        return buildList {
            for (depth in 1 until parts.size) {
                byName[parts.take(depth).joinToString("::")]?.deckId?.let(::add)
            }
        }
    }

    var expandedIds by rememberSaveable {
        mutableStateOf(
            selectedIds.flatMap { id -> byId[id]?.let(::ancestorsOf).orEmpty() }.toSet(),
        )
    }

    // Keep ancestors expanded whenever any subdeck is selected (including newly added subdecks).
    LaunchedEffect(selectedIds, allDecks) {
        val required = selectedIds.flatMap { id -> byId[id]?.let(::ancestorsOf).orEmpty() }
        if (required.any { it !in expandedIds }) {
            expandedIds = expandedIds + required
        }
    }

    val atLimit = selectedIds.size >= maxSelection
    val items =
        remember(allDecks, selectedIds, expandedIds, query, atLimit) {
            val trimmed = query.trim()
            if (trimmed.isNotEmpty()) {
                allDecks
                    .filter { it.name.contains(trimmed, ignoreCase = true) }
                    .map { deck ->
                        val parts = deck.name.split("::")
                        val chosen = deck.deckId in selectedIds
                        PickerItem(
                            key = deck.deckId,
                            name = parts.last(),
                            path = parts.dropLast(1).joinToString(" › ").takeIf { it.isNotEmpty() },
                            checked = if (chosen) ToggleableState.On else ToggleableState.Off,
                            enabled = chosen || !atLimit,
                        )
                    }
            } else {
                buildList {
                    fun visit(
                        parentId: Long?,
                        level: Int,
                    ) {
                        for (deck in childrenByParent[parentId].orEmpty()) {
                            val hasChildren = childrenByParent[deck.deckId].orEmpty().isNotEmpty()
                            val isExpanded = deck.deckId in expandedIds
                            val chosen = deck.deckId in selectedIds
                            add(
                                PickerItem(
                                    key = deck.deckId,
                                    name = deck.name.substringAfterLast("::"),
                                    level = level,
                                    expanded = if (hasChildren) isExpanded else null,
                                    checked = if (chosen) ToggleableState.On else ToggleableState.Off,
                                    enabled = chosen || !atLimit,
                                ),
                            )
                            if (hasChildren && isExpanded) {
                                visit(deck.deckId, level + 1)
                            }
                        }
                    }
                    visit(null, 0)
                }
            }
        }

    PickerSheet(
        title = stringResource(CommonString.select_decks_title),
        subtitle = if (atLimit) stringResource(R.string.widget_config_limit_reached, maxSelection) else null,
        onDismiss = onDismiss,
        query = query,
        onQueryChange = { query = it },
        prompt = stringResource(R.string.widget_config_search_decks),
        items = items,
        noMatch = stringResource(R.string.widget_config_no_decks_match),
        onChoose = { item ->
            val deck = byId[item.key as Long] ?: return@PickerSheet
            if (deck.deckId !in selectedIds) {
                expandedIds = expandedIds + ancestorsOf(deck)
            }
            onToggle(deck)
        },
        onExpand = { item ->
            val id = item.key as Long
            expandedIds = if (id in expandedIds) expandedIds - id else expandedIds + id
        },
        footer = {
            PrimaryButton(
                label = stringResource(CommonString.multimedia_editor_field_editing_done),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                size = ButtonSize.Large,
            )
        },
    )
}
