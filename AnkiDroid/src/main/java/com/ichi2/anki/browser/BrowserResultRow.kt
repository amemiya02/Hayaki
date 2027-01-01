// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import android.util.LruCache
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.model.CardsOrNotes
import com.ichi2.compose.theme.FoundationColors
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.Motion
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.segmentShape
import com.ichi2.compose.ui.Placeholder
import com.ichi2.compose.ui.focusRing
import com.ichi2.compose.ui.rememberPlaceholderVisible
import net.ankiweb.rsdroid.BackendException
import timber.log.Timber
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import anki.search.BrowserRow.Color as EngineRowColor

/** Separates the levels of a Deck path, as the study bar and the deck chip show it */
private const val DECK_PATH_SEPARATOR = " › "

private val mediaFilenameRegex = Regex("\uD83D\uDD09(.*?)\uD83D\uDD09") // 🔉(.*?)🔉

/**
 * Strips instances of '🔉filename.mp3🔉' if [showMediaFilenames] is not set
 */
internal fun removeSounds(
    input: String,
    showMediaFilenames: Boolean,
): String {
    if (showMediaFilenames) return input
    return mediaFilenameRegex.replace(input, "")
}

/**
 * What one result shows. Loaded on a background thread, and only for the results on screen.
 *
 * @param title the first line
 * @param details the parts of the second line, joined with a middle dot
 * @param template the Card Template's name, for results which list Cards of several: see [ListedTemplates]
 * @param labels when the row is due, or its state. A row of chosen columns can have none, and a Note's
 * Cards can be in several states.
 * @param inactive whether one of the row's Cards is suspended or buried
 */
internal data class BrowserResultRow(
    val title: String,
    val details: List<String> = emptyList(),
    val template: String = "",
    val labels: List<DueLabel> = emptyList(),
    val flags: List<Flag> = emptyList(),
    val marked: Boolean = false,
    val inactive: Boolean = false,
) {
    /** A rough size in bytes, for the cache of rows */
    val size: Int get() = (title.length + details.sumOf(String::length) + template.length) * 2 + 256
}

/**
 * Bounded cache of loaded [BrowserResultRow]s kept in [CardBrowserViewModel] so returning to
 * Browse shows cached text on the first frame, and invalidating a revision keeps old content on
 * screen until the refreshed row finishes loading.
 */
internal class BrowserRowCache(
    maxBytes: Int = MAX_BYTES,
) {
    private data class Entry(
        val row: BrowserResultRow,
        val revision: Int,
    )

    private val lru =
        object : LruCache<CardOrNoteId, Entry>(maxBytes) {
            override fun sizeOf(
                key: CardOrNoteId,
                value: Entry,
            ): Int = value.row.size
        }

    private var lastResults: CardBrowserViewModel.RenderedResults? = null
    private var lastColumns: BrowserColumnCollection? = null
    private var lastMode: CardsOrNotes? = null
    private var revision: Int = 0

    val sizeBytes: Int get() = lru.size()
    val maxSizeBytes: Int get() = lru.maxSize()

    fun updateScope(
        results: CardBrowserViewModel.RenderedResults,
        columns: BrowserColumnCollection,
        mode: CardsOrNotes,
    ) {
        if (lastColumns != null && (lastColumns != columns || lastMode != mode)) {
            lru.evictAll()
            revision++
        } else if (lastResults != null && lastResults !== results) {
            // Keep overlapping rows visible while forcing a fresh background read for the new result set.
            revision++
        }
        lastResults = results
        lastColumns = columns
        lastMode = mode
    }

    /** Marks cached rows stale while keeping them readable via [peek] until refreshed. */
    fun markStale() {
        revision++
    }

    fun peek(id: CardOrNoteId): BrowserResultRow? = lru.get(id)?.row

    fun getFresh(id: CardOrNoteId): BrowserResultRow? = lru.get(id)?.takeIf { it.revision == revision }?.row

    fun put(
        id: CardOrNoteId,
        row: BrowserResultRow,
    ) {
        lru.put(id, Entry(row, revision))
    }

    companion object {
        const val MAX_BYTES = 256 * 1024
    }
}

/**
 * The Card Templates of the results loaded so far. Rows name theirs only once there are several:
 * "Card 1" on every row says nothing.
 */
internal class ListedTemplates {
    private val names = mutableStateSetOf<String>()

    val areSeveral: Boolean get() = names.size > 1

    fun add(name: String) {
        if (name.isNotBlank() && !areSeveral) names.add(name)
    }
}

/**
 * Loads the row of [id].
 *
 * With the columns Anki starts with, this is the standard row: the sort field, the answer and the
 * Deck, and when it is due. Once the user chooses [columns], the first is the title and the others
 * follow in their order, with Due at the end of the row.
 */
internal suspend fun loadBrowserResultRow(
    id: CardOrNoteId,
    mode: CardsOrNotes,
    showMediaFilenames: Boolean,
    columns: BrowserColumnCollection,
): BrowserResultRow? =
    withCol {
        try {
            val row = backend.browserRowForId(id.cardOrNoteId)
            val cards = if (mode == CardsOrNotes.CARDS) listOf(getCard(id.cardOrNoteId)) else cardIdsOfNote(id.cardOrNoteId).map(::getCard)
            val dueLabel = browserDue(cards)?.let(::dueLabel)
            val keys = columns.engineKeys(mode)

            fun cell(column: CardBrowserColumn): String {
                val content = row.cellsList.getOrNull(keys.indexOf(column.ankiColumnKey))?.text
                val text = removeSounds(content.orEmpty(), showMediaFilenames)
                return when (column) {
                    // A Deck reads as its path, which wraps between levels rather than inside a name
                    CardBrowserColumn.DECK -> text.replace("::", DECK_PATH_SEPARATOR)
                    CardBrowserColumn.DUE -> dueLabel?.text.orEmpty()
                    CardBrowserColumn.CREATED, CardBrowserColumn.EDITED, CardBrowserColumn.CHANGED -> localizedDate(text)
                    else -> text
                }
            }

            val states = cards.mapNotNull { it.inactiveState }.distinct()
            val base =
                BrowserResultRow(
                    title = "",
                    flags =
                        cards
                            .map { Flag.fromCode(it.flags and 7) }
                            .distinct()
                            .filterNot { it == Flag.NONE }
                            .sortedBy(Flag::code),
                    marked =
                        when (row.color) {
                            EngineRowColor.COLOR_MARKED -> true
                            EngineRowColor.COLOR_DEFAULT, EngineRowColor.COLOR_SUSPENDED, EngineRowColor.COLOR_BURIED -> false
                            // a Flag's colour hides the mark
                            else ->
                                cards
                                    .first()
                                    .note(this)
                                    .tags
                                    .any { it.equals("marked", ignoreCase = true) }
                        },
                    inactive = states.isNotEmpty(),
                )
            if (columns.isDefault(mode)) {
                base.copy(
                    title = cell(CardBrowserColumn.SFLD),
                    details = listOf(cell(CardBrowserColumn.ANSWER), cell(CardBrowserColumn.DECK)).filter(String::isNotBlank),
                    template = if (mode == CardsOrNotes.CARDS) cell(CardBrowserColumn.CARD) else "",
                    labels = listOfNotNull(dueLabel),
                )
            } else {
                val first = columns.columns.first()
                val others = columns.columns.drop(1)
                base.copy(
                    title = cell(first),
                    details = (others - CardBrowserColumn.DUE).map(::cell).filter(String::isNotBlank),
                    labels =
                        if (CardBrowserColumn.DUE in others) {
                            listOfNotNull(dueLabel)
                        } else {
                            states.map(::dueLabel)
                        },
                )
            }
        } catch (e: BackendException) {
            // An edit or sync can remove this ID before the pending search refresh.
            Timber.d(e, "Browser row no longer available: %s", id)
            null
        }
    }

private val Card.inactiveState: BrowserDue?
    get() =
        when (queue) {
            QueueType.Suspended -> BrowserDue.Suspended
            QueueType.ManuallyBuried, QueueType.SiblingBuried -> BrowserDue.Buried
            else -> null
        }

private val engineDateRegex = Regex("""(\d{4}-\d{2}-\d{2})(?: @ (\d{2}:\d{2}))?""")

/** The Engine writes dates as "2026-12-15" or "2026-12-15 @ 09:56". Other text is returned as it is. */
@VisibleForTesting
internal fun localizedDate(
    text: String,
    locale: Locale = Locale.getDefault(),
): String {
    val (day, time) = engineDateRegex.matchEntire(text)?.destructured ?: return text
    return try {
        val date = LocalDate.parse(day)
        if (time.isEmpty()) {
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)
        } else {
            DateTimeFormatter
                .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(locale)
                .format(date.atTime(LocalTime.parse(time)))
        }
    } catch (e: DateTimeException) {
        Timber.w(e, "unexpected date from the Engine")
        text
    }
}

/**
 * One result: the Flag's stripe at the leading edge, the title over the details, and when it is due.
 *
 * @param showTemplate whether [BrowserResultRow.template] ends the second line
 */
@Composable
internal fun BrowserResult(
    row: BrowserResultRow?,
    flagNames: Map<Flag, String>,
    isFirst: Boolean,
    isLast: Boolean,
    isSelected: Boolean,
    isInSelection: Boolean,
    isInPane: Boolean,
    showTemplate: Boolean,
    truncated: Boolean,
    fontScale: Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRightClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val colors = foundation.colors
    val scheme = MaterialTheme.colorScheme
    val motion = foundation.motion
    val signals = LocalHayakiSignals.current
    val rightClick by rememberUpdatedState(onRightClick)
    // Selected rows are Soft Slate; on a tablet while selecting, the open pane row stays distinct with a 2dp accent outline.
    val softSlate = isSelected || (isInPane && !isInSelection)
    val paneOutline = isInPane && isInSelection
    val primaryInk = if (softSlate) scheme.onSecondaryContainer else colors.onBackground
    val secondaryInk = if (softSlate) scheme.onSecondaryContainer else colors.onBackgroundMuted
    val titleStyle = remember(foundation.type.rowTitle, fontScale) { foundation.type.rowTitle.scaledBy(fontScale) }
    val detailStyle = remember(foundation.type.body, fontScale) { foundation.type.body.scaledBy(fontScale) }
    val maxLines = if (truncated) 1 else Int.MAX_VALUE
    val interactions = remember { MutableInteractionSource() }
    val shape = segmentShape(isFirst, isLast)
    val showPlaceholder = rememberPlaceholderVisible(loading = row == null)
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = foundation.spacing.screenMargin)
            .padding(top = if (isFirst) 0.dp else SEGMENT_GAP)
            .clip(shape)
            .background(if (softSlate) scheme.secondaryContainer else scheme.surfaceContainerLow)
            .then(if (paneOutline) Modifier.border(2.dp, colors.emphasis, shape) else Modifier)
            .focusRing(interactions, shape)
            .pointerInput(row != null) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (row == null || event.type != PointerEventType.Press || !event.buttons.isSecondaryPressed) continue
                        event.changes.forEach { it.consume() }
                        rightClick()
                    }
                }
            }.combinedClickable(
                enabled = row != null,
                interactionSource = interactions,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel =
                    stringResource(
                        if (isInSelection) R.string.browse_select_range else R.string.browse_select_row,
                    ),
                role = if (isInSelection) Role.Checkbox else null,
            ).then(
                if (isInSelection) Modifier.semantics { toggleableState = ToggleableState(isSelected) } else Modifier,
            ),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = ROW_MIN_HEIGHT)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = isInSelection,
                enter = expandHorizontally(motion.expand(), expandFrom = Alignment.Start) + fadeIn(motion.state()),
                exit = shrinkHorizontally(motion.quick(Motion.Accelerate), shrinkTowards = Alignment.Start) + fadeOut(motion.quick()),
            ) {
                Box(Modifier.width(SELECTION_COLUMN_WIDTH), contentAlignment = Alignment.CenterStart) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = null,
                        colors =
                            CheckboxDefaults.colors(
                                checkedColor = colors.emphasis,
                                checkmarkColor = colors.background,
                                uncheckedColor = secondaryInk,
                            ),
                    )
                }
            }
            if (row == null) {
                if (showPlaceholder) {
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Placeholder(120.dp, 12.dp)
                        Placeholder(200.dp, 10.dp)
                    }
                }
            } else {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = row.title,
                        style = titleStyle,
                        color = if (row.inactive) secondaryInk else primaryInk,
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val details = if (showTemplate && row.template.isNotBlank()) row.details + row.template else row.details
                    if (details.isNotEmpty()) {
                        Text(
                            text = details.joinToString(" · "),
                            style = detailStyle,
                            color = secondaryInk,
                            maxLines = maxLines,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (row.marked) {
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        painterResource(R.drawable.symbol_star),
                        contentDescription = stringResource(R.string.browse_state_marked),
                        modifier = Modifier.size(18.dp),
                        tint = secondaryInk,
                    )
                }
                if (row.labels.isNotEmpty()) {
                    Spacer(Modifier.width(12.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        row.labels.forEach { label ->
                            Text(
                                text = label.text,
                                modifier = Modifier.semantics { contentDescription = label.spoken },
                                style = detailStyle.copy(fontFeatureSettings = "tnum"),
                                color = label.tone.color(signals, muted = secondaryInk),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        if (row != null && row.flags.isNotEmpty()) {
            // one stripe, shared by the Flags of a Note's Cards
            Column(
                Modifier
                    .matchParentSize()
                    .padding(start = FLAG_STRIPE_START, top = FLAG_STRIPE_VERTICAL, bottom = FLAG_STRIPE_VERTICAL)
                    .wrapContentWidth(Alignment.Start)
                    .clip(CircleShape),
            ) {
                row.flags.forEach { flag ->
                    Box(
                        Modifier
                            .width(FLAG_STRIPE_WIDTH)
                            .weight(1f)
                            .background(colors.flag(flag))
                            .semantics { flagNames[flag]?.let { contentDescription = it } },
                    )
                }
            }
        }
    }
}

private fun TextStyle.scaledBy(scale: Float) = copy(fontSize = fontSize * scale, lineHeight = lineHeight * scale)

private val ROW_MIN_HEIGHT = 64.dp

private val SELECTION_COLUMN_WIDTH = 36.dp

private val SEGMENT_GAP = 2.dp

private val FLAG_STRIPE_WIDTH = 4.dp
private val FLAG_STRIPE_START = 6.dp
private val FLAG_STRIPE_VERTICAL = 12.dp

internal fun FoundationColors.flag(flag: Flag): Color =
    when (flag) {
        Flag.NONE -> onBackgroundMuted
        Flag.RED -> flagRed
        Flag.ORANGE -> flagOrange
        Flag.GREEN -> flagGreen
        Flag.BLUE -> flagBlue
        Flag.PINK -> flagPink
        Flag.TURQUOISE -> flagTurquoise
        Flag.PURPLE -> flagPurple
    }
