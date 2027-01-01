// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.rememberNestedScrollInteropConnection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextMeasurer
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
import com.ichi2.anki.ui.formatCount
import com.ichi2.anki.ui.label
import com.ichi2.compose.theme.FoundationType
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.theme.segmentShape
import com.ichi2.compose.ui.Placeholder
import com.ichi2.compose.ui.focusRing
import com.ichi2.compose.ui.rememberPlaceholderVisible
import kotlin.time.Duration.Companion.milliseconds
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

    /** The study options of a Deck: a screen reader's action on its row, as in its menu */
    fun onStudyOptions(deckId: DeckId)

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
    /** Highlights the selected Deck row in Soft Slate (two-pane tablet layout). */
    highlightSelected: Boolean = false,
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
            highlightSelected = highlightSelected,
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
    highlightSelected: Boolean,
    modifier: Modifier,
) {
    val foundation = MaterialTheme.foundation
    val motion = foundation.motion
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val deepestLevel = remember(state.decks) { state.decks.maxOfOrNull { it.depth }?.coerceAtLeast(1) ?: 1 }
    val hasExpandableDeck = remember(state.decks) { state.decks.any { it.canCollapse } }
    val leadingWidth by animateDpAsState(
        targetValue = if (hasExpandableDeck) LEADING_SLOT else ROW_START_INSET,
        animationSpec = if (animate) motion.timed(EXPAND_MILLIS) else snap(),
        label = "deck leading slot width",
    )
    val chevronSlotAlpha by animateFloatAsState(
        targetValue = if (hasExpandableDeck) 1f else 0f,
        animationSpec = if (animate) motion.timed(EXPAND_MILLIS) else snap(),
        label = "deck chevron slot alpha",
    )
    val showHeadings =
        remember(state.decks, state.studiedToday) {
            state.decks.any { it.hasCardsLeft } || state.studiedToday == 0
        }
    // S-12: when the collection's selected deck is a hidden Default Deck on tablets, highlight the
    // same visible deck the right pane opens with (first with cards left, else first) without mutating
    // the collection's selection.
    val fallbackSelectedDid =
        remember(state.decks, highlightSelected) {
            if (highlightSelected && state.decks.none { it.isSelected }) {
                state.decks.firstOrNull { it.hasCardsLeft }?.did ?: state.decks.firstOrNull()?.did
            } else {
                null
            }
        }
    // converted before it is multiplied: Android enlarges a large size less than a small one
    val nameEm =
        with(density) {
            foundation.type.rowTitle.fontSize
                .toDp()
        }
    val preferredNameWidth = nameEm * PREFERRED_NAME_EMS
    ScheduleNextCardsRefresh(state.nextCards, state.dueToday, actions::onNextCardReady)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val horizontalPadding = contentPadding.calculateLeftPadding(layoutDirection) + contentPadding.calculateRightPadding(layoutDirection)
        val contentWidth = (maxWidth - horizontalPadding - foundation.spacing.screenMargin * 2 - ROW_END_PADDING).coerceAtLeast(0.dp)
        val nameWidth = contentWidth - leadingWidth - NAME_END_PADDING
        val countsUnderNames = density.fontScale >= COUNTS_UNDER_NAME_SCALE
        val columnWidths = countColumnWidths(state.decks, contentWidth, acrossRow = countsUnderNames)
        val countsWidth = if (countsUnderNames) 0.dp else columnWidths.reduce(Dp::plus)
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
                    visible = showHeadings,
                    // only while Decks pass under it, so that a background image shows through it at rest
                    modifier = if (stuck) Modifier.background(foundation.colors.background) else Modifier,
                )
            }
            itemsIndexed(state.decks, key = { _, deck -> deck.did }) { index, deck ->
                val indent = indentPerLevel * deck.depth
                val inlineNameWidth = nameWidth - indent - countsWidth - deck.marksWidth
                val nameStyle = foundation.type.nameOf(deck)
                // The counts stay beside the name, however long it is. At large text sizes they are under it, and
                // also where a narrow screen or a deep tree leaves so little room that the name would be cut or a word split.
                val countsInline =
                    when {
                        countsUnderNames -> false
                        inlineNameWidth >= nameEm * LONG_WORD_EMS -> true
                        else ->
                            remember(deck.lastDeckNameComponent, inlineNameWidth, density, nameStyle) {
                                measurer.fits(
                                    name = deck.lastDeckNameComponent,
                                    style = nameStyle,
                                    width = with(density) { inlineNameWidth.roundToPx() },
                                    maxLines =
                                        when {
                                            inlineNameWidth >= preferredNameWidth -> Int.MAX_VALUE
                                            inlineNameWidth >= nameEm * MINIMUM_NAME_EMS -> NAME_LINES
                                            else -> 1
                                        },
                                )
                            }
                    }
                DeckRow(
                    deck = deck,
                    columnWidths = columnWidths,
                    countsInline = countsInline,
                    indent = indent,
                    hasExpandableDeck = hasExpandableDeck,
                    leadingWidth = leadingWidth,
                    chevronSlotAlpha = chevronSlotAlpha,
                    actions = actions,
                    animate = animate,
                    rowOpacity = rowOpacity,
                    highlightSelected = highlightSelected && (deck.isSelected || deck.did == fallbackSelectedDid),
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
 * each count says its own queue. Keeps its 24dp height when hidden (all done for today).
 */
@Composable
private fun CountHeadings(
    columnWidths: List<Dp>,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = COLUMN_HEADINGS_MIN_HEIGHT)
                .clearAndSetSemantics {}
                .padding(horizontal = foundation.spacing.screenMargin)
                .padding(top = 4.dp, bottom = 4.dp, end = ROW_END_PADDING),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (visible) {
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
    hasExpandableDeck: Boolean,
    leadingWidth: Dp,
    chevronSlotAlpha: Float,
    actions: DeckListActions,
    animate: Boolean,
    rowOpacity: Float,
    highlightSelected: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val interactions = remember { MutableInteractionSource() }
    val shape = segmentShape(isFirst, isLast)
    val rowBackground by animateColorAsState(
        targetValue = if (highlightSelected) scheme.secondaryContainer else scheme.surfaceContainerLow,
        animationSpec = foundation.motion.state(),
        label = "deck row fill",
    )
    val studyOptions =
        CustomAccessibilityAction(stringResource(CommonR.string.menu__study_options)) {
            actions.onStudyOptions(deck.did)
            true
        }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = foundation.spacing.screenMargin)
                .padding(top = if (isFirst) 0.dp else SEGMENT_GAP)
                .clip(shape)
                .background(rowBackground.copy(alpha = rowOpacity))
                .focusRing(interactions, shape)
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
                    interactionSource = interactions,
                    onLongClickLabel = stringResource(CommonR.string.deck_list_deck_actions),
                    onLongClick = { actions.onDeckLongClick(deck.did) },
                    onClick = { actions.onDeckClick(deck.did) },
                ).semantics {
                    if (deck.isSelected) selected = true
                    customActions = listOf(studyOptions)
                }.padding(end = ROW_END_PADDING),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.End,
    ) {
        // the marker and the counts keep to the first line of the name
        Row(Modifier.fillMaxWidth().padding(start = indent)) {
            if (hasExpandableDeck) {
                DeckMarker(
                    deck = deck,
                    leadingWidth = leadingWidth,
                    slotAlpha = chevronSlotAlpha,
                    animate = animate,
                    onToggle = { actions.onToggleExpand(deck.did) },
                )
            } else {
                Spacer(Modifier.width(leadingWidth))
            }
            DeckName(
                deck = deck,
                maxLines = if (countsInline) NAME_LINES else Int.MAX_VALUE,
                modifier =
                    Modifier
                        .weight(1f)
                        .alignByBaseline()
                        .padding(top = NAME_PADDING, bottom = if (countsInline) NAME_PADDING else 4.dp, end = NAME_END_PADDING),
            )
            if (countsInline) DeckCounts(deck, columnWidths, Modifier.alignByBaseline())
        }
        if (!countsInline) DeckCounts(deck, columnWidths, Modifier.padding(bottom = NAME_PADDING))
    }
}

/**
 * The Deck's name, in ink: the current Deck is semibold, a Filtered Deck has a funnel after its
 * name, and the current Deck's accent bookmark always follows its name (after the funnel when
 * filtered). The accent never colours the name.
 */
@Composable
private fun DeckName(
    deck: DisplayDeckNode,
    maxLines: Int,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val style = foundation.type.nameOf(deck)
    val firstLine = Modifier.height(with(LocalDensity.current) { style.lineHeight.toDp() }).wrapContentHeight()
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(MARK_GAP),
    ) {
        Text(
            text = deck.lastDeckNameComponent,
            style = style,
            color = foundation.colors.onBackground,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            // the name takes the row's width unless a glyph follows it, which then sits right after it
            modifier = Modifier.weight(1f, fill = deck.marksWidth == 0.dp),
        )
        if (deck.filtered) {
            Icon(
                painter = painterResource(R.drawable.symbol_filter_alt),
                contentDescription = stringResource(CommonR.string.deck_list_filtered_deck),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = firstLine.size(FUNNEL_SIZE),
            )
        }
        if (deck.isSelected) CurrentDeckMark(firstLine)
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
    Canvas(modifier.size(width = BOOKMARK_WIDTH, height = 16.dp).semantics { contentDescription = label }) {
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

/**
 * The chevron of a Deck with sub-Decks, turning as it opens. Only laid out when at least one
 * visible Deck can expand; its 48dp touch target reaches into the space before the name.
 */
@Composable
private fun DeckMarker(
    deck: DisplayDeckNode,
    leadingWidth: Dp,
    slotAlpha: Float,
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
    val lineHeight =
        with(LocalDensity.current) {
            foundation.type.rowTitle.lineHeight
                .toDp()
        }
    Box(
        modifier =
            Modifier
                .size(leadingWidth, lineHeight + NAME_PADDING * 2)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .width(foundation.spacing.touchTarget)
                .then(toggle)
                .padding(end = (foundation.spacing.touchTarget - leadingWidth).coerceAtLeast(0.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (deck.canCollapse) {
            Icon(
                painter = painterResource(CommonR.drawable.symbol_chevron_right),
                contentDescription = null,
                tint = foundation.colors.onBackgroundMuted,
                modifier = Modifier.size(24.dp).alpha(slotAlpha).rotate(turn),
            )
        }
    }
}

/** The Deck's counts under their headings, or a neutral check and "Done" when none are left today */
@Composable
private fun DeckCounts(
    deck: DisplayDeckNode,
    columnWidths: List<Dp>,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    if (!deck.hasCardsLeft) {
        Row(
            modifier = modifier.width(columnWidths.reduce(Dp::plus)),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // a neutral check: green means Due, not done (docs/redesign/ink-and-signal.md §4.1 rule 3)
            Icon(
                painter = painterResource(CommonR.drawable.symbol_check),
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
    val resources = LocalResources.current
    Row(modifier) {
        Queue.entries.forEachIndexed { index, queue ->
            val count = deck.count(queue)
            val description = stringResource(CommonR.string.deck_list_count_description, queue.label(), count)
            Text(
                text = resources.formatCount(count),
                style = foundation.type.countColumn,
                // a zero is shown, in muted ink, so an empty column reads as none left (audit A11)
                color = if (count == 0) foundation.colors.onBackgroundMuted else queue.color(LocalHayakiSignals.current),
                maxLines = 1,
                softWrap = false,
                modifier =
                    Modifier
                        .width(columnWidths[index])
                        .wrapContentWidth(Alignment.End)
                        .width(IntrinsicSize.Max)
                        .semantics { contentDescription = description },
            )
        }
    }
}

/** The name of [deck], semibold when it is the current one */
private fun FoundationType.nameOf(deck: DisplayDeckNode): TextStyle =
    if (deck.isSelected) rowTitle.copy(fontWeight = FontWeight.SemiBold) else rowTitle

/** Whether [name] is whole within [maxLines] lines of [width] pixels, with none of its words split */
private fun TextMeasurer.fits(
    name: String,
    style: TextStyle,
    width: Int,
    maxLines: Int,
): Boolean {
    if (width <= 0) return false
    val layout = measure(name, style, constraints = Constraints(maxWidth = width))
    return layout.lineCount <= maxLines && layout.multiParagraph.intrinsics.minIntrinsicWidth <= width
}

/** The room of the glyphs after the Deck's name */
private val DisplayDeckNode.marksWidth: Dp
    get() = (if (filtered) MARK_GAP + FUNNEL_SIZE else 0.dp) + (if (isSelected) MARK_GAP + BOOKMARK_WIDTH else 0.dp)

/** The numbers in the count columns: the size of the Deck names, with figures of one width */
private val FoundationType.countColumn: TextStyle
    get() = rowTitle.copy(fontFeatureSettings = "tnum")

/**
 * The width of each count column, shared by the headings and every Deck: its heading or the largest
 * figure in the list, and a gap before it. Under the names the columns share the whole row
 * ([acrossRow]), unless one of them needs more than a third of it.
 */
@Composable
private fun countColumnWidths(
    decks: List<DisplayDeckNode>,
    availableWidth: Dp,
    acrossRow: Boolean,
): List<Dp> {
    val foundation = MaterialTheme.foundation
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val resources = LocalResources.current
    return remember(decks, availableWidth, acrossRow, foundation.type, density, resources, measurer) {
        val widths =
            Queue.entries.map { queue ->
                val count = decks.maxOfOrNull { it.count(queue) } ?: 0
                with(density) {
                    val countWidth = measurer.measure(resources.formatCount(count), foundation.type.countColumn).size.width
                    val headingWidth = measurer.measure(queue.heading(), foundation.type.label).size.width
                    (maxOf(countWidth, headingWidth).toDp() + COUNT_GAP).coerceAtLeast(COUNT_COLUMN_MIN)
                }
            }
        val third = availableWidth / Queue.entries.size
        if (acrossRow && widths.all { it <= third }) return@remember widths.map { third }
        val scale = (availableWidth / widths.reduce(Dp::plus)).coerceAtMost(1f)
        widths.map { it * scale }
    }
}

/** How far a sub-Deck is indented under its parent; a deep tree on a narrow screen indents less */
private val NESTED_INDENT = 16.dp
private val MIN_NESTED_INDENT = 8.dp

/** The leading slot when at least one Deck can expand, or 16dp row inset when the list is flat (32dp from screen edge) */
private val LEADING_SLOT = 40.dp
private val ROW_START_INSET = 16.dp
private val COLUMN_HEADINGS_MIN_HEIGHT = 24.dp

/** In this width, in ems of the Deck name, a long word such as "Pharmacology" is whole */
private const val LONG_WORD_EMS = 7

/** The width, in ems of the Deck name, the deepest Deck's name keeps beside its counts */
private const val PREFERRED_NAME_EMS = 5

/** Narrower than this, in ems, a name that does not fit on one line takes the row above its counts */
private const val MINIMUM_NAME_EMS = 3

/** A Deck name beside its counts takes up to this many lines, then ends in an ellipsis: the Deck's menu has it in full */
private const val NAME_LINES = 3

/** From this text scale up, the counts are under the name, in three equal columns */
private const val COUNTS_UNDER_NAME_SCALE = 1.75f

/** The space between the rows of the segmented list */
private val SEGMENT_GAP = 2.dp

/** Room between the last count and the container's edge */
private val ROW_END_PADDING = 16.dp

/** The glyphs after a Deck name, and the space before each */
private val FUNNEL_SIZE = 18.dp
private val BOOKMARK_WIDTH = 12.dp
private val MARK_GAP = 8.dp

/** Room after a Deck name */
private val NAME_END_PADDING = 8.dp

/** Room above and below a Deck name */
private val NAME_PADDING = 12.dp

/** A count column is at least this wide */
private val COUNT_COLUMN_MIN = 36.dp

/** The least space between a count or a heading and the column before it */
private val COUNT_GAP = 12.dp

/** Opening or closing a Deck: the chevron turns and the sub-Decks settle in this time */
private const val EXPAND_MILLIS = 200

/** Whether any of the Deck's new, learning or due Cards are left today */
private val DisplayDeckNode.hasCardsLeft: Boolean
    get() = newCount > 0 || lrnCount > 0 || revCount > 0

/** The items of the list before the first Deck: the Today strip, when it shows, and the headings */
internal val DeckListScreenState.itemsBeforeDecks: Int
    get() = if (showsToday) 2 else 1

/**
 * First-load placeholder for Decks (S-11): after 300ms while the list is still loading, shows the
 * Today strip's three still bars and 8 placeholder rows of 56dp in one Surface group. No spinner.
 */
@Composable
internal fun DeckListLoadingPlaceholder(
    contentPadding: PaddingValues = PaddingValues(),
    modifier: Modifier = Modifier,
) {
    if (!rememberPlaceholderVisible(loading = true, after = FIRST_LOAD_PLACEHOLDER_DELAY)) return
    val foundation = MaterialTheme.foundation
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = foundation.spacing.screenMargin),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 76.dp)
                    .padding(top = 4.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Placeholder(width = 148.dp, height = 16.dp)
            Placeholder(width = 240.dp, height = 6.dp, modifier = Modifier.fillMaxWidth())
            Placeholder(width = 200.dp, height = 12.dp)
        }
        Spacer(Modifier.height(COLUMN_HEADINGS_MIN_HEIGHT))
        repeat(PLACEHOLDER_ROW_COUNT) { index ->
            val shape = segmentShape(isFirst = index == 0, isLast = index == PLACEHOLDER_ROW_COUNT - 1)
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = if (index == 0) 0.dp else SEGMENT_GAP)
                        .clip(shape)
                        .background(scheme.surfaceContainerLow)
                        .heightIn(min = foundation.spacing.deckRow)
                        .padding(horizontal = ROW_START_INSET),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Placeholder(width = if (index % 2 == 0) 132.dp else 96.dp, height = 14.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Placeholder(width = 20.dp, height = 14.dp)
                    Placeholder(width = 20.dp, height = 14.dp)
                    Placeholder(width = 24.dp, height = 14.dp)
                }
            }
        }
    }
}

private val FIRST_LOAD_PLACEHOLDER_DELAY = 300.milliseconds
private const val PLACEHOLDER_ROW_COUNT = 8
