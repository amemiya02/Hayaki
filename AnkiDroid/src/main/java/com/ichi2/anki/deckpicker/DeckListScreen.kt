// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.R
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.introduction.Welcome
import com.ichi2.anki.introduction.WelcomeActions
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.sched.Counts.Queue
import com.ichi2.anki.ui.color
import com.ichi2.anki.ui.label
import com.ichi2.compose.theme.FoundationType
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import com.ichi2.anki.common.android.R as CommonR

/** What a person can do on the deck list ([DeckListScreen]) */
interface DeckListActions : WelcomeActions {
    /** The Study action: every Deck with Cards due, one after the other */
    fun onStudyAll()

    /** Study the current Deck alone: a screen reader's action on the Study button */
    fun onStudyCurrentDeck(deckId: DeckId)

    /** Custom Study of the current Deck: a screen reader's action on the Study button */
    fun onCustomStudy(deckId: DeckId)

    /** Nothing was left, and the learning Card the Today strip was counting down to is back */
    fun onNextCardReady()

    /** Study the Deck, or open the finished screen when nothing is left in it */
    fun onDeckClick(deckId: DeckId)

    /** The counts of a Deck were tapped: its study options */
    fun onDeckCountsClick(deckId: DeckId)

    /** The Deck's menu: rename, options, export, delete... */
    fun onDeckLongClick(deckId: DeckId)

    /** The Deck's menu at a mouse position, in pixels from the deck list's top-left corner */
    fun onDeckRightClick(
        deckId: DeckId,
        x: Float,
        y: Float,
    )

    fun onToggleExpand(deckId: DeckId)
}

/**
 * The deck list (docs/redesign/ink-and-signal.md §6.1): the [TodayStrip], then the Deck tree as one segmented list with
 * three columns of counts under their headings, New, Learn and Due, which stay at the top while the
 * Decks scroll. A Newcomer without Decks is told what to do first.
 */
@Composable
fun DeckListScreen(
    state: DeckListScreenState,
    actions: DeckListActions,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(),
    /** Opacity of the deck rows, below 1 when a background image should show through them. */
    rowOpacity: Float = 1f,
) {
    val context = LocalContext.current
    var animate by remember(context) { mutableStateOf(Animations.areAnimationsEnabled(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        animate = Animations.areAnimationsEnabled(context)
    }
    val root = modifier.semantics { testTagsAsResourceId = true }
    if (state.isEmptyCollection) {
        Welcome(
            actions = actions,
            contentPadding = contentPadding,
            modifier =
                root
                    .testTag("${LocalContext.current.packageName}:id/no_decks_placeholder")
                    // hands scrolling to the bottom bar's HideViewOnScrollBehavior
                    .nestedScroll(rememberNestedScrollInteropConnection()),
        )
    } else {
        Decks(
            state = state,
            actions = actions,
            listState = listState,
            contentPadding = contentPadding,
            animate = animate,
            rowOpacity = rowOpacity,
            modifier = root,
        )
    }
}

@Composable
private fun Decks(
    state: DeckListScreenState,
    actions: DeckListActions,
    listState: LazyListState,
    contentPadding: PaddingValues,
    animate: Boolean,
    rowOpacity: Float,
    modifier: Modifier,
) {
    val foundation = MaterialTheme.foundation
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val deepestLevel = remember(state.decks) { state.decks.maxOfOrNull { it.depth }?.coerceAtLeast(1) ?: 1 }
    val nameStyle = foundation.type.rowTitle
    val preferredNameWidth = with(density) { (nameStyle.fontSize * PREFERRED_NAME_EMS).toDp() }
    val minimumNameWidth = with(density) { (nameStyle.fontSize * MINIMUM_NAME_EMS).toDp() }
    ScheduleNextCardsRefresh(state.nextCards, state.dueToday, actions::onNextCardReady)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val horizontalPadding = contentPadding.calculateLeftPadding(layoutDirection) + contentPadding.calculateRightPadding(layoutDirection)
        val contentWidth = (maxWidth - horizontalPadding - foundation.spacing.screenMargin * 2 - ROW_END_PADDING).coerceAtLeast(0.dp)
        val nameWidth = contentWidth - foundation.spacing.touchTarget - NAME_END_PADDING
        val columnWidths =
            countColumnWidths(
                decks = state.decks,
                availableWidth = contentWidth,
                roomBesideNames = nameWidth - MIN_NESTED_INDENT * deepestLevel - preferredNameWidth,
            )
        val countsWidth = columnWidths.reduce(Dp::plus)
        // A deep tree indents less, so its deepest names keep a readable width beside their counts
        val indentPerLevel = ((nameWidth - countsWidth - preferredNameWidth) / deepestLevel).coerceIn(MIN_NESTED_INDENT, NESTED_INDENT)
        LazyColumn(
            state = listState,
            // hands scrolling to the bottom bar's HideViewOnScrollBehavior
            modifier = Modifier.fillMaxSize().nestedScroll(rememberNestedScrollInteropConnection()),
            contentPadding = contentPadding,
        ) {
            if (state.showsToday) {
                item(key = "today") { TodayStrip(state = state, animate = animate) }
            }
            stickyHeader(key = "columns") {
                val stuck by remember(listState, state.itemsBeforeDecks) {
                    derivedStateOf {
                        val columns = state.itemsBeforeDecks - 1
                        listState.firstVisibleItemIndex > columns ||
                            (listState.firstVisibleItemIndex == columns && listState.firstVisibleItemScrollOffset > 0)
                    }
                }
                CountHeadings(
                    columnWidths = columnWidths,
                    // only while Decks pass under it, so that a background image shows through it at rest
                    modifier = if (stuck) Modifier.background(foundation.colors.background) else Modifier,
                )
            }
            itemsIndexed(state.decks, key = { _, deck -> deck.did }) { index, deck ->
                val indent = indentPerLevel * deck.depth
                val inlineNameWidth = nameWidth - indent - countsWidth
                // The counts stay beside a name of up to two lines. At large text sizes, or when a
                // longer name or a deep tree leaves it no room, they move under it.
                val countsInline =
                    density.fontScale < COUNTS_UNDER_NAME_SCALE &&
                        inlineNameWidth > 0.dp &&
                        remember(deck.lastDeckNameComponent, inlineNameWidth, density, nameStyle) {
                            val width = with(density) { inlineNameWidth.roundToPx() }
                            val name = measurer.measure(deck.lastDeckNameComponent, nameStyle, constraints = Constraints(maxWidth = width))
                            name.lineCount <= if (inlineNameWidth >= minimumNameWidth) NAME_LINES else 1
                        }
                DeckRow(
                    deck = deck,
                    columnWidths = columnWidths,
                    countsInline = countsInline,
                    indent = indent,
                    actions = actions,
                    animate = animate,
                    rowOpacity = rowOpacity,
                    isFirst = index == 0,
                    isLast = index == state.decks.lastIndex,
                    modifier =
                        if (animate) {
                            Modifier.animateItem(
                                fadeInSpec = tween(EXPAND_MILLIS),
                                placementSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
                                fadeOutSpec = tween(EXPAND_MILLIS),
                            )
                        } else {
                            Modifier
                        },
                )
            }
            item(key = "end") { Spacer(Modifier.height(8.dp)) }
        }
    }
}

/**
 * The headings of the count columns, as on Anki's desktop deck list. Screen readers skip them:
 * each count says its own queue.
 */
@Composable
private fun CountHeadings(
    columnWidths: List<Dp>,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clearAndSetSemantics {}
                .padding(horizontal = foundation.spacing.screenMargin)
                .padding(top = 8.dp, bottom = 6.dp, end = ROW_END_PADDING),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.Bottom,
    ) {
        Queue.entries.forEachIndexed { index, queue ->
            Text(
                text = queue.heading(),
                style = foundation.type.label,
                color = foundation.colors.onBackgroundMuted,
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.width(columnWidths[index]),
            )
        }
    }
}

/** New, Learn or Due: the headings of Anki's desktop deck list, as the Engine translates them */
private fun Queue.heading(): String =
    when (this) {
        Queue.NEW -> TR.actionsNew()
        Queue.LRN -> TR.decksLearnHeader()
        Queue.REV -> TR.decksReviewHeader()
    }

@Composable
private fun DeckRow(
    deck: DisplayDeckNode,
    columnWidths: List<Dp>,
    countsInline: Boolean,
    indent: Dp,
    actions: DeckListActions,
    animate: Boolean,
    rowOpacity: Float,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val onCountsClick = { actions.onDeckCountsClick(deck.did) }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = foundation.spacing.screenMargin)
                .padding(top = if (isFirst) 0.dp else SEGMENT_GAP)
                .clip(segmentShape(isFirst, isLast))
                .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = rowOpacity))
                .heightIn(min = if (deck.depth == 0) foundation.spacing.deckRow else foundation.spacing.deckRowNested)
                .testTag("${LocalContext.current.packageName}:id/deck_name")
                .onGloballyPositioned { coordinates = it }
                .pointerInput(deck.did) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type != PointerEventType.Press || !event.buttons.isSecondaryPressed) continue
                            val change = event.changes.first()
                            val inList = coordinates?.localToRoot(change.position) ?: change.position
                            change.consume()
                            actions.onDeckRightClick(deck.did, inList.x, inList.y)
                        }
                    }
                }.combinedClickable(
                    role = Role.Button,
                    onLongClickLabel = stringResource(CommonR.string.deck_list_deck_actions),
                    onLongClick = { actions.onDeckLongClick(deck.did) },
                    onClick = { actions.onDeckClick(deck.did) },
                ).semantics { if (deck.isSelected) selected = true }
                .padding(end = ROW_END_PADDING),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.End,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = indent),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeckMarker(deck = deck, animate = animate, onToggle = { actions.onToggleExpand(deck.did) })
            DeckName(
                deck = deck,
                maxLines = if (countsInline) NAME_LINES else Int.MAX_VALUE,
                modifier = Modifier.weight(1f).padding(top = 8.dp, bottom = 8.dp, end = NAME_END_PADDING),
            )
            if (countsInline) DeckCounts(deck, columnWidths, onCountsClick)
        }
        if (!countsInline) DeckCounts(deck, columnWidths, onCountsClick)
    }
}

/**
 * The Deck's name, in ink: the current Deck is semibold, a Filtered Deck has a funnel after its
 * name, and a current Deck with sub-Decks has its bookmark there, as its chevron holds the leading
 * slot (docs/redesign/ink-and-signal.md §4.1 rule 4, §5.3). The accent never colours the name.
 */
@Composable
private fun DeckName(
    deck: DisplayDeckNode,
    maxLines: Int,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val style = foundation.type.rowTitle
    val bookmarked = deck.isSelected && deck.canCollapse
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = deck.lastDeckNameComponent,
            style = if (deck.isSelected) style.copy(fontWeight = FontWeight.SemiBold) else style,
            color = foundation.colors.onBackground,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            // the name takes the row's width unless a glyph follows it, which then sits right after it
            modifier = Modifier.weight(1f, fill = !deck.filtered && !bookmarked),
        )
        if (deck.filtered) {
            Icon(
                painter = painterResource(R.drawable.symbol_filter_alt),
                contentDescription = stringResource(CommonR.string.deck_list_filtered_deck),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        if (bookmarked) CurrentDeckMark()
    }
}

/**
 * The current Deck's bookmark, in the accent, as on the app icon. Drawn rather than an icon: the
 * Material Symbols in `tools/material-symbols/symbols.lock` have no bookmark yet.
 */
@Composable
private fun CurrentDeckMark(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.foundation.colors.emphasis
    val label = TR.browsingCurrentDeck()
    Canvas(modifier.size(width = 12.dp, height = 16.dp).semantics { contentDescription = label }) {
        val notch = size.height * 0.7f
        val ribbon =
            Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width, size.height)
                lineTo(size.width / 2, notch)
                lineTo(0f, size.height)
                close()
            }
        drawPath(ribbon, accent)
    }
}

/** The chevron of a Deck with sub-Decks, turning as it opens; a bookmark marks the current Deck */
@Composable
private fun DeckMarker(
    deck: DisplayDeckNode,
    animate: Boolean,
    onToggle: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val toggle =
        if (deck.canCollapse) {
            val label = stringResource(if (deck.collapsed) CommonR.string.expand else CommonR.string.collapse)
            Modifier.clickable(role = Role.Button, onClick = onToggle).semantics { contentDescription = label }
        } else {
            Modifier
        }
    // the chevron points along the reading direction when closed, and down when open
    val open = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -90f else 90f
    val target = if (deck.collapsed) 0f else open
    val turn =
        if (animate) {
            val animatedTurn by animateFloatAsState(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 520f),
                label = "deck chevron",
            )
            animatedTurn
        } else {
            target
        }
    Box(
        modifier = Modifier.size(foundation.spacing.touchTarget).then(toggle),
        contentAlignment = Alignment.Center,
    ) {
        when {
            deck.canCollapse ->
                Icon(
                    painter = painterResource(CommonR.drawable.symbol_chevron_right),
                    contentDescription = null,
                    tint = foundation.colors.onBackgroundMuted,
                    modifier = Modifier.size(24.dp).rotate(turn),
                )
            deck.isSelected -> CurrentDeckMark()
        }
    }
}

/** The Deck's counts under their headings, or a neutral check and "Done" when none are left today */
@Composable
private fun DeckCounts(
    deck: DisplayDeckNode,
    columnWidths: List<Dp>,
    onClick: () -> Unit,
) {
    val foundation = MaterialTheme.foundation
    val clickable =
        Modifier
            .heightIn(min = foundation.spacing.touchTarget)
            .clip(foundation.shapes.small)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(CommonR.string.menu__study_options),
                onClick = onClick,
            )
    if (!deck.hasCardsLeft) {
        Row(
            modifier = clickable.width(columnWidths.reduce(Dp::plus)).semantics(mergeDescendants = true) { },
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // a neutral check: green means Due, not done (docs/redesign/ink-and-signal.md §4.1 rule 3)
            Icon(
                painter = painterResource(R.drawable.symbol_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(CommonR.string.deck_list_done),
                style = foundation.type.body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    Row(modifier = clickable, verticalAlignment = Alignment.CenterVertically) {
        Queue.entries.forEachIndexed { index, queue ->
            val count = deck.count(queue)
            val description = stringResource(CommonR.string.deck_list_count_description, queue.label(), count)
            Text(
                text = count.toString(),
                style = foundation.type.countColumn,
                // a zero is shown, in muted ink, so an empty column reads as none left (audit A11)
                color = if (count == 0) foundation.colors.onBackgroundMuted else queue.color(LocalHayakiSignals.current),
                textAlign = TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.width(columnWidths[index]).semantics { contentDescription = description },
            )
        }
    }
}

/** The numbers in the count columns: the size of the Deck names, with figures of one width */
private val FoundationType.countColumn: TextStyle
    get() = rowTitle.copy(fontFeatureSettings = "tnum")

/**
 * The width of each count column, shared by the headings and every Deck: 48dp, or more when a
 * count or its heading needs it at a large text size. When that leaves the deepest names less than
 * [roomBesideNames], on a narrow screen, the columns are only as wide as their text.
 */
@Composable
private fun countColumnWidths(
    decks: List<DisplayDeckNode>,
    availableWidth: Dp,
    roomBesideNames: Dp,
): List<Dp> {
    val foundation = MaterialTheme.foundation
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(decks, availableWidth, roomBesideNames, foundation.type, foundation.spacing.countColumn, density, measurer) {
        val textWidths =
            Queue.entries.map { queue ->
                val count = decks.maxOfOrNull { it.count(queue) } ?: 0
                with(density) {
                    val countWidth = measurer.measure(count.toString(), foundation.type.countColumn).size.width
                    val headingWidth = measurer.measure(queue.heading(), foundation.type.label).size.width
                    maxOf(countWidth, headingWidth).toDp() + COUNT_GAP
                }
            }
        val widths = textWidths.map { it.coerceAtLeast(foundation.spacing.countColumn) }
        val chosen = if (widths.reduce(Dp::plus) <= roomBesideNames) widths else textWidths
        val scale = (availableWidth / chosen.reduce(Dp::plus)).coerceAtMost(1f)
        chosen.map { it * scale }
    }
}

/** How far a sub-Deck is indented under its parent; a deep tree on a narrow screen indents less */
private val NESTED_INDENT = 16.dp
private val MIN_NESTED_INDENT = 8.dp

/** The width, in ems of the Deck name, the deepest Deck's name keeps beside its counts */
private const val PREFERRED_NAME_EMS = 5

/** Narrower than this, in ems, a name that does not fit on one line takes the row above its counts */
private const val MINIMUM_NAME_EMS = 3

/** A Deck name beside its counts takes up to this many lines */
private const val NAME_LINES = 2

/** From this text scale up, the counts move under the name */
private const val COUNTS_UNDER_NAME_SCALE = 1.75f

/** The segmented list: the space between its rows, and its outer and inner corners */
private val SEGMENT_GAP = 2.dp
private val SEGMENT_OUTER_CORNER = 20.dp
private val SEGMENT_INNER_CORNER = 4.dp

/** Room between the last count and the container's edge */
private val ROW_END_PADDING = 16.dp

/** Room after a Deck name */
private val NAME_END_PADDING = 8.dp

/** The least space between a count or a heading and the column before it */
private val COUNT_GAP = 6.dp

/** Opening or closing a Deck: the chevron turns and the sub-Decks settle in this time */
private const val EXPAND_MILLIS = 200

/** Whether any of the Deck's new, learning or due Cards are left today */
private val DisplayDeckNode.hasCardsLeft: Boolean
    get() = newCount > 0 || lrnCount > 0 || revCount > 0

/** The items of the list before the first Deck: the Today strip, when it shows, and the headings */
internal val DeckListScreenState.itemsBeforeDecks: Int
    get() = if (showsToday) 2 else 1

/** The corners of a row in a segmented list: the list's own at its ends, small ones between rows */
internal fun segmentShape(
    isFirst: Boolean,
    isLast: Boolean,
): RoundedCornerShape {
    val top = if (isFirst) SEGMENT_OUTER_CORNER else SEGMENT_INNER_CORNER
    val bottom = if (isLast) SEGMENT_OUTER_CORNER else SEGMENT_INNER_CORNER
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}
