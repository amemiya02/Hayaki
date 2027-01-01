// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import android.content.res.Resources
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.R
import com.ichi2.anki.browser.flag
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.anki.libanki.sched.Counts.Queue
import com.ichi2.anki.ui.color
import com.ichi2.anki.ui.formatCount
import com.ichi2.anki.ui.minutesText
import com.ichi2.anki.ui.queueCount
import com.ichi2.anki.ui.queueWord
import com.ichi2.anki.ui.spokenCounts
import com.ichi2.anki.ui.spokenMinutesLeft
import com.ichi2.anki.ui.spokenSentences
import com.ichi2.compose.theme.HayakiSignals
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import com.ichi2.compose.ui.Placeholder
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.text.BreakIterator
import com.ichi2.anki.common.android.R as CommonR

/** Separates the levels of a Deck path; mirrored in right-to-left text. */
private const val DECK_PATH_SEPARATOR = " › "
private const val DECK_PATH_LINES = 3

/** From this text size on, the remaining time leaves its room to the Deck's name */
private const val NO_TIME_FONT_SCALE = 1.75f

/** The time also goes where it would leave the Deck's name less than this many letters */
private const val DECK_NAME_MIN_LETTERS = 6

private val TITLES_PADDING = 6.dp
private val MARK_SIZE = 18.dp
private val MARK_SPACING = 4.dp
private val PROGRESS_HEIGHT = 4.dp
private val UNDERLINE_THICKNESS = 1.5.dp
private val UNDERLINE_CLEARANCE = 2.dp
private const val UNDERLINE_SLIDE_MILLIS = 120

/**
 * The text of the study bar (docs/redesign/ink-and-signal.md §5.4): the Card's [marks], the Deck's name and the remaining
 * time, above the remaining counts with their words. The back button, undo and the menu sit either side of it.
 *
 * The title line and counts line are always laid out at their final heights, even before the first Card loads or when counts
 * are hidden, so Back, Undo, the Card frame and Show answer never move.
 *
 * A [notice] takes the place of the counts for a moment, so nothing is drawn over the Card:
 * after a Rating the [UndoFeedbackChip], or a message. While the chip shows, the whole centre of
 * the bar is its button, at least 48dp tall, and tapping it calls [onUndo].
 *
 * The View it is in gets the width that the Deck's name needs beside a Flag and a mark as its [View.getMinimumWidth].
 */
@Composable
fun StudyBarTitles(
    state: StudyBarState,
    modifier: Modifier = Modifier,
    marks: CardMarks = CardMarks(),
    notice: StudyBarNotice? = null,
    onUndo: () -> Unit = {},
) {
    val foundation = MaterialTheme.foundation
    val motion = foundation.motion
    val nameNeeds = deckNameMinWidth(state.deckPath.lastOrNull().orEmpty())
    val besideName = with(LocalDensity.current) { (TITLES_PADDING.roundToPx() + MARK_SIZE.roundToPx() + MARK_SPACING.roundToPx()) * 2 }
    val host = LocalView.current.parent as? View
    LaunchedEffect(host, nameNeeds, besideName) { host?.minimumWidth = besideName + nameNeeds }
    val titleHeight = lineHeight(foundation.type.studyTitle)
    val countHeight = lineHeight(foundation.type.studyCount) + UNDERLINE_CLEARANCE

    Column(
        modifier =
            modifier
                .heightIn(min = foundation.spacing.touchTarget)
                .noticeTarget(notice, onUndo)
                .padding(TITLES_PADDING),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Crossfade(
            targetState = state.isLoaded,
            animationSpec = motion.quick(),
            label = "study bar title",
        ) { loaded ->
            if (!loaded) {
                Box(Modifier.height(titleHeight), contentAlignment = Alignment.CenterStart) {
                    Placeholder(width = 120.dp, height = 12.dp)
                }
            } else {
                StudyBarTitle(state, marks, nameNeeds, titleHeight)
            }
        }
        NoticeSlot(notice, slotHeight = countHeight) { shown ->
            when (shown) {
                is StudyBarNotice.Rated -> UndoFeedbackChip(shown)
                is StudyBarNotice.Message -> StudyBarMessage(shown)
                null ->
                    Crossfade(
                        targetState = state.isLoaded,
                        animationSpec = motion.quick(),
                        label = "study bar counts",
                    ) { loaded ->
                        when {
                            !loaded ->
                                Box(Modifier.height(countHeight), contentAlignment = Alignment.CenterStart) {
                                    Placeholder(width = 168.dp, height = 10.dp)
                                }
                            state.counts != null -> StudyBarCounts(state.counts, state.minutesLeft, countHeight)
                            else -> Spacer(Modifier.height(countHeight))
                        }
                    }
            }
        }
    }
}

/** How tall one line of text in [style] is, at the current text size */
@Composable
private fun lineHeight(style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(measurer, style, density) {
        with(density) {
            measurer
                .measure(" ", style, maxLines = 1)
                .size.height
                .toDp()
        }
    }
}

/** How wide [name] is in the study bar, or its first [DECK_NAME_MIN_LETTERS] letters and the ellipsis where that is less */
@Composable
private fun deckNameMinWidth(name: String): Int {
    val style = MaterialTheme.foundation.type.studyTitle
    val measurer = rememberTextMeasurer()
    return remember(name, style, measurer) {
        val letters = BreakIterator.getCharacterInstance().apply { setText(name) }
        val end = letters.next(DECK_NAME_MIN_LETTERS)
        val cut = if (end == BreakIterator.DONE) name else name.take(end) + "…"
        minOf(measurer.widthOf(name, style), measurer.widthOf(cut, style))
    }
}

/** How many pixels [text] takes on one line */
private fun TextMeasurer.widthOf(
    text: String,
    style: TextStyle,
) = measure(text, style, softWrap = false, maxLines = 1).size.width

/** The Flag in its own colour and the mark in muted ink, aligned with the name's optical centre */
@Composable
private fun CardMarkIcons(marks: CardMarks) {
    val colors = MaterialTheme.foundation.colors
    val language =
        LocalResources.current.configuration.locales[0]
            .language
    val markOffset = if (language == "zh" || language == "ja") (-1).dp else 0.dp
    if (marks.flag != null) {
        Icon(
            painter = painterResource(R.drawable.symbol_flag),
            contentDescription = marks.flagName,
            tint = colors.flag(marks.flag),
            modifier = Modifier.offset(y = markOffset).size(MARK_SIZE),
        )
    }
    if (marks.isMarked) {
        Icon(
            painter = painterResource(R.drawable.symbol_star),
            contentDescription = stringResource(R.string.browse_state_marked),
            tint = colors.onBackgroundMuted,
            modifier = Modifier.offset(y = markOffset).size(MARK_SIZE),
        )
    }
}

/**
 * "中文 › HSK 4 · 9 min", after the Card's [marks]. A screen reader hears the marks and the Deck's whole path, and the
 * time with the counts ([studyCountsDescription]) unless the counts are hidden. Parents appear in 400 Muted whenever they
 * fit without truncating the Deck's own name; the time is left out where the Deck's name would have less than [nameNeeds].
 */
@Composable
private fun StudyBarTitle(
    state: StudyBarState,
    marks: CardMarks,
    nameNeeds: Int,
    lineHeight: Dp,
) {
    val foundation = MaterialTheme.foundation
    val resources = LocalResources.current
    val density = LocalDensity.current
    val minutes = state.minutesLeft
    val description =
        listOfNotNull(
            marks.flagName,
            stringResource(R.string.browse_state_marked).lowercase(resources.configuration.locales[0]).takeIf { marks.isMarked },
            state.deckPath.joinToString(DECK_PATH_SEPARATOR).takeIf { it.isNotEmpty() },
            minutes?.takeIf { state.counts == null }?.let(resources::spokenMinutesLeft),
        ).joinToString(resources.getString(CommonR.string.spoken_separator))
    val parents =
        if (state.deckPath.size > 1) {
            state.deckPath.dropLast(1).joinToString(DECK_PATH_SEPARATOR) + DECK_PATH_SEPARATOR
        } else {
            null
        }
    val name = state.deckPath.lastOrNull().orEmpty()
    val nameStyle = foundation.type.studyTitle
    val parentStyle = foundation.type.rowTitle
    val time =
        minutes
            ?.takeIf { density.fontScale < NO_TIME_FONT_SCALE }
            ?.let { " · " + resources.minutesText(it.coerceAtLeast(1)) }
    val timeStyle = foundation.type.body.copy(fontFeatureSettings = "tnum")
    val measurer = rememberTextMeasurer()
    val nameWidth = remember(name, nameStyle, measurer) { measurer.widthOf(name, nameStyle) }
    val parentsWidth = remember(parents, parentStyle, measurer) { parents?.let { measurer.widthOf(it, parentStyle) } ?: 0 }
    val timeWidth = remember(time, timeStyle, measurer) { time?.let { measurer.widthOf(it, timeStyle) } ?: 0 }
    val rowSemantics =
        if (description.isNotEmpty() && (name.isNotEmpty() || time != null)) {
            Modifier.clearAndSetSemantics { contentDescription = description }
        } else {
            Modifier
        }
    Row(
        modifier =
            Modifier
                // two scripts on one baseline take more than one line's height, and the bar never changes its own
                .height(lineHeight)
                .then(rowSemantics),
        horizontalArrangement = Arrangement.spacedBy(MARK_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CardMarkIcons(marks)
        if (name.isNotEmpty() || time != null) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val timeFits = time != null && constraints.maxWidth - timeWidth >= nameNeeds
                val reservedTime = if (timeFits) timeWidth else 0
                val parentsFit = parents != null && parentsWidth + nameWidth + reservedTime <= constraints.maxWidth
                Row(Modifier.fillMaxWidth()) {
                    if (parentsFit) {
                        Text(
                            text = parents,
                            style = parentStyle,
                            color = foundation.colors.onBackgroundMuted,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                    if (name.isNotEmpty()) {
                        Text(
                            text = name,
                            style = nameStyle,
                            color = foundation.colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                        )
                    }
                    if (timeFits) {
                        Text(
                            text = time,
                            style = timeStyle,
                            color = foundation.colors.onBackgroundMuted,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * While a notice shows, the bar's centre speaks for it, once, as a polite live region; the counts
 * changing after each Rating are not announced. While the Undo chip shows, the centre is its button.
 */
@Composable
private fun Modifier.noticeTarget(
    notice: StudyBarNotice?,
    onUndo: () -> Unit,
): Modifier =
    when (notice) {
        is StudyBarNotice.Rated -> {
            val rating = ratingName(notice.rating)
            val description = stringResource(CommonR.string.undo_rating_a11y, rating, notice.spokenInterval)
            clickable(
                onClickLabel = stringResource(CommonR.string.undo_rating, rating),
                role = Role.Button,
                onClick = onUndo,
            ).semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = description
            }
        }
        is StudyBarNotice.Message ->
            semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = notice.text
            }
        null -> this
    }

/**
 * The counts line, or the notice in its place: a notice grows in over [StudyBarNotices.CHIP_ENTER]
 * and leaves over [StudyBarNotices.CHIP_EXIT]. The slot keeps [slotHeight] at all times so a 28dp
 * Undo chip never moves the Deck's name or the Card frame.
 */
@Composable
private fun NoticeSlot(
    notice: StudyBarNotice?,
    slotHeight: Dp,
    content: @Composable (StudyBarNotice?) -> Unit,
) {
    val motion = MaterialTheme.foundation.motion
    AnimatedContent(
        targetState = notice,
        modifier =
            Modifier.layout { measurable, constraints ->
                val heightPx = slotHeight.roundToPx().coerceAtMost(constraints.maxHeight)
                if (heightPx <= 0) return@layout layout(0, 0) {}
                val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                // Top-align when taller than slotHeight (e.g. 28dp Undo chip at 100%) so it never climbs into the title line.
                val y = ((heightPx - placeable.height) / 2).coerceAtLeast(0)
                layout(placeable.width, heightPx) {
                    placeable.placeRelative(0, y)
                }
            },
        transitionSpec = {
            val transform =
                when {
                    !motion.enabled -> EnterTransition.None togetherWith ExitTransition.None
                    targetState != null -> {
                        val enter = motion.timed<Float>(StudyBarNotices.CHIP_ENTER.inWholeMilliseconds.toInt())
                        (fadeIn(enter) + scaleIn(enter, initialScale = 0.9f)) togetherWith fadeOut(enter)
                    }
                    else -> {
                        val exit = motion.timed<Float>(StudyBarNotices.CHIP_EXIT.inWholeMilliseconds.toInt())
                        fadeIn(exit) togetherWith (fadeOut(exit) + scaleOut(exit, targetScale = 0.9f))
                    }
                }
            // never animate the bar's size, which would move the Card
            transform using SizeTransform(clip = false) { _, _ -> snap() }
        },
        contentAlignment = Alignment.CenterStart,
        label = "study bar notice",
    ) { shown -> content(shown) }
}

/**
 * "↶ Good · 3d" on the Rating's opaque tint: 28dp tall with 8dp corners, starting at 56dp where the
 * counts stand. The bar's centre around it is the button and speaks for it.
 */
@Composable
fun UndoFeedbackChip(
    feedback: StudyBarNotice.Rated,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val signals = LocalHayakiSignals.current
    val (signal, tint) =
        when (feedback.rating) {
            Rating.AGAIN -> signals.learning to signals.learningTint
            Rating.HARD -> signals.hard to signals.hardTint
            Rating.GOOD -> signals.due to signals.dueTint
            Rating.EASY, Rating.UNRECOGNIZED -> signals.new to signals.newTint
        }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val style = foundation.type.studyCount
    Row(
        modifier =
            modifier
                .clearAndSetSemantics {}
                .heightIn(min = 28.dp)
                .clip(foundation.shapes.small)
                .background(tint)
                .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.symbol_undo),
            contentDescription = null,
            tint = muted,
            modifier = Modifier.size(16.dp),
        )
        Row(
            modifier = Modifier.weight(1f, fill = false),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = ratingName(feedback.rating),
                style = style,
                color = signal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            val intervalStyle = style.copy(fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum")
            Text(text = "·", style = intervalStyle, color = muted)
            Text(
                text = feedback.interval,
                // the interval takes the direction of its own text, so `<10m` reads the same in Arabic
                style = intervalStyle.copy(textDirection = TextDirection.Content),
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * A message in place of the counts, in the caption size so that two lines barely grow the bar.
 * A leech warning is set in the Learning colour.
 */
@Composable
private fun StudyBarMessage(message: StudyBarNotice.Message) {
    val foundation = MaterialTheme.foundation
    Text(
        text = message.text,
        modifier = Modifier.clearAndSetSemantics {},
        style = foundation.type.caption,
        color = if (message.isLeech) LocalHayakiSignals.current.learning else foundation.colors.onBackground,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Again, Hard, Good or Easy, as the answer buttons name them */
@Composable
private fun ratingName(rating: Rating): String =
    stringResource(
        when (rating) {
            Rating.AGAIN -> CommonR.string.ease_button_again
            Rating.HARD -> CommonR.string.ease_button_hard
            Rating.GOOD -> CommonR.string.ease_button_good
            Rating.EASY, Rating.UNRECOGNIZED -> CommonR.string.ease_button_easy
        },
    )

/**
 * A Deck's path in the Study title role, its levels split by muted › separators, so a long path
 * wraps between levels rather than inside a name. When the whole path would take more than
 * [maxLines], the ancestors give way to "… › " and the Deck's own name; a screen reader still
 * hears the full path.
 */
@Composable
fun DeckPath(
    deckPath: List<String>,
    modifier: Modifier = Modifier,
    maxLines: Int = DECK_PATH_LINES,
) {
    val foundation = MaterialTheme.foundation
    val style = foundation.type.studyTitle
    val separatorStyle = SpanStyle(color = foundation.colors.onBackgroundMuted, fontWeight = FontWeight.Normal)
    val fullPath =
        buildAnnotatedString {
            deckPath.forEachIndexed { index, part ->
                if (index > 0) withStyle(separatorStyle) { append(DECK_PATH_SEPARATOR) }
                append(part)
            }
        }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val omitAncestors =
            deckPath.size > 1 &&
                measurer
                    .measure(
                        fullPath,
                        style,
                        overflow = TextOverflow.Ellipsis,
                        maxLines = maxLines,
                        constraints = Constraints(maxWidth = constraints.maxWidth),
                    ).didOverflowHeight
        val visiblePath =
            if (omitAncestors) {
                buildAnnotatedString {
                    withStyle(separatorStyle) { append("…$DECK_PATH_SEPARATOR") }
                    append(deckPath.last())
                }
            } else {
                fullPath
            }
        Text(
            text = visiblePath,
            modifier = if (omitAncestors) Modifier.semantics { contentDescription = fullPath.text } else Modifier,
            style = style,
            color = foundation.colors.onBackground,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * "8 new · 1 learning · 12 due": the current queue's word and number stand in its signal colour
 * with a drawn 1.5dp rounded line 2dp below the text that slides to the next queue in 120ms.
 * Other queues show their figure in its signal colour (or muted when zero) and their word muted.
 * Digits crossfade in 90ms when they change; the words do not. Where the words do not fit on one
 * line, the words give way and the numbers stay.
 */
@Composable
private fun StudyBarCounts(
    counts: StudyCounts,
    minutesLeft: Int?,
    lineHeight: Dp,
) {
    val foundation = MaterialTheme.foundation
    val motion = foundation.motion
    val resources = LocalResources.current
    val signals = LocalHayakiSignals.current
    val muted = foundation.colors.onBackgroundMuted
    val measurer = rememberTextMeasurer()
    val style = foundation.type.studyCount
    val description = resources.studyCountsDescription(counts, minutesLeft)
    val spans = remember { mutableStateMapOf<Queue, Pair<Float, Float>>() }
    val activeQueue = counts.activeQueue
    val activeSpan = activeQueue?.let { spans[it] }
    val lineStart = remember { Animatable(0f) }
    val lineEnd = remember { Animatable(0f) }
    var hasPositionedUnderline by remember { mutableStateOf(false) }
    LaunchedEffect(activeSpan, motion.enabled) {
        val span = activeSpan ?: return@LaunchedEffect
        if (!hasPositionedUnderline || !motion.enabled) {
            lineStart.snapTo(span.first)
            lineEnd.snapTo(span.second)
            hasPositionedUnderline = true
        } else {
            val spec = motion.timed<Float>(UNDERLINE_SLIDE_MILLIS)
            coroutineScope {
                launch { lineStart.animateTo(span.first, spec) }
                launch { lineEnd.animateTo(span.second, spec) }
            }
        }
    }
    val lineColorSpec = motion.timed<Color>(UNDERLINE_SLIDE_MILLIS)
    val targetLineColor =
        when {
            activeQueue == null -> Color.Transparent
            counts.of(activeQueue) == 0 -> muted
            else -> activeQueue.color(signals)
        }
    val lineColor by animateColorAsState(targetLineColor, lineColorSpec, label = "queue underline color")

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(lineHeight)
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.CenterStart,
    ) {
        val withWords = resources.studyCountsText(counts, signals, muted, words = true)
        val fits = measurer.measure(withWords, style, softWrap = false, maxLines = 1).size.width <= constraints.maxWidth
        Row(
            modifier =
                Modifier
                    .padding(bottom = UNDERLINE_CLEARANCE)
                    .drawWithContent {
                        drawContent()
                        val startPx = lineStart.value
                        val endPx = lineEnd.value
                        if (activeSpan != null && endPx > startPx) {
                            val strokePx = UNDERLINE_THICKNESS.toPx()
                            val cap = strokePx / 2f
                            val y = size.height + UNDERLINE_CLEARANCE.toPx() - cap
                            val startX = (startPx + cap).coerceAtMost(endPx - cap)
                            val endX = (endPx - cap).coerceAtLeast(startX)
                            drawLine(
                                color = lineColor,
                                start = Offset(startX, y),
                                end = Offset(endX, y),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round,
                            )
                        }
                    },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Queue.entries.forEachIndexed { index, queue ->
                if (index > 0) {
                    Text(
                        text = " · ",
                        style = style.copy(fontWeight = FontWeight.Normal),
                        color = muted,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                val count = counts.of(queue)
                val isActive = activeQueue == queue
                val figureColor = if (count == 0) muted else queue.color(signals)
                val figureWeight = if (count == 0) FontWeight.Normal else FontWeight.Medium
                val wordColor = if (isActive && count > 0) figureColor else muted
                val wordWeight = if (isActive && count > 0) FontWeight.Medium else FontWeight.Normal
                val formatted = resources.formatCount(count)
                val (prefix, suffix) =
                    if (fits) {
                        val full = resources.queueCount(queue, count)
                        val numberAt = full.indexOf(formatted)
                        if (numberAt >= 0) {
                            full.substring(0, numberAt) to full.substring(numberAt + formatted.length)
                        } else {
                            "" to " ${resources.queueWord(queue)}"
                        }
                    } else {
                        "" to ""
                    }
                Row(
                    modifier =
                        Modifier.onPlaced { coordinates ->
                            val x = coordinates.positionInParent().x
                            spans[queue] = x to (x + coordinates.size.width)
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (prefix.isNotEmpty()) {
                        Text(
                            text = prefix,
                            style = style.copy(fontWeight = wordWeight),
                            color = wordColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    AnimatedContent(
                        targetState = formatted,
                        transitionSpec = {
                            fadeIn(motion.quick()) togetherWith fadeOut(motion.quick()) using SizeTransform(clip = false) { _, _ -> snap() }
                        },
                        label = "queue count ${queue.name}",
                    ) { digits ->
                        Text(
                            text = digits,
                            style = style.copy(fontWeight = figureWeight),
                            color = figureColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (suffix.isNotEmpty()) {
                        Text(
                            text = suffix,
                            style = style.copy(fontWeight = wordWeight),
                            color = wordColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

internal fun Resources.studyCountsText(
    counts: StudyCounts,
    signals: HayakiSignals,
    muted: Color,
    words: Boolean,
): AnnotatedString =
    buildAnnotatedString {
        Queue.entries.forEachIndexed { index, queue ->
            if (index > 0) append(" · ")
            val count = counts.of(queue)
            val isActive = counts.activeQueue == queue
            val color = if (count == 0) muted else queue.color(signals)
            val weight = if (count == 0) FontWeight.Normal else FontWeight.Medium
            if (words) {
                val full = queueCount(queue, count)
                val number = formatCount(count)
                val numberStart = full.indexOf(number)
                val wordColor = if (isActive && count > 0) color else muted
                val wordWeight = if (isActive && count > 0) FontWeight.Medium else FontWeight.Normal
                val start = length
                append(full)
                addStyle(SpanStyle(color = wordColor, fontWeight = wordWeight), start, start + full.length)
                if (numberStart >= 0) {
                    addStyle(SpanStyle(color = color, fontWeight = weight), start + numberStart, start + numberStart + number.length)
                }
            } else {
                withStyle(SpanStyle(color = color, fontWeight = weight)) { append(formatCount(count)) }
            }
        }
    }

/** "8 new, 1 learning, 12 due, current: due, about 9 minutes.", for screen readers */
internal fun Resources.studyCountsDescription(
    counts: StudyCounts,
    minutesLeft: Int?,
): String {
    val facts =
        listOfNotNull(
            spokenCounts(Counts(counts.newCount, counts.learnCount, counts.reviewCount)),
            counts.activeQueue?.let { getString(CommonR.string.study_bar_current_queue, queueWord(it)) },
            minutesLeft?.let(::spokenMinutesLeft),
        )
    return spokenSentences(listOf(facts.joinToString(getString(CommonR.string.spoken_separator))))
}

/**
 * How much of the session is studied: a 4dp round-ended track inset 16dp under the study bar,
 * gliding forward with a critically damped spring. Always laid out at 4dp so the Card frame never
 * moves when counts load or are hidden.
 */
@Composable
fun StudyProgress(
    progress: Float?,
    modifier: Modifier = Modifier,
    isLoaded: Boolean = true,
) {
    val foundation = MaterialTheme.foundation
    val motion = foundation.motion
    if (progress == null) {
        if (!isLoaded) {
            val trackColor = foundation.colors.outline
            Canvas(
                modifier
                    .fillMaxWidth()
                    .padding(horizontal = foundation.spacing.studyMargin)
                    .height(PROGRESS_HEIGHT),
            ) {
                val radius = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(color = trackColor, cornerRadius = radius)
            }
        } else {
            Spacer(modifier.fillMaxWidth().height(PROGRESS_HEIGHT))
        }
        return
    }
    val target = progress.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = if (motion.enabled) spring(dampingRatio = 1f, stiffness = 400f) else snap(),
        label = "study progress",
    )
    // the session's progress is a status, so it is neutral: the accent marks only actions (docs/redesign/ink-and-signal.md §4.1 rule 2)
    val trackColor = foundation.colors.outline
    val fillColor = foundation.colors.onBackgroundMuted
    Canvas(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = foundation.spacing.studyMargin)
                .height(PROGRESS_HEIGHT)
                .progressSemantics(target),
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, cornerRadius = radius)
        val fillWidth = (size.width * animated).coerceIn(0f, size.width)
        if (fillWidth > 0f) {
            val startX = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) size.width - fillWidth else 0f
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(startX, 0f),
                size = Size(fillWidth, size.height),
                cornerRadius = radius,
            )
        }
    }
}

/** Back, at the start of the study bar: drawn in the bar's ink, never the default black */
@Composable
fun StudyBackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(CommonR.drawable.symbol_arrow_back),
            contentDescription = stringResource(androidx.appcompat.R.string.abc_action_bar_up_description),
            tint = MaterialTheme.foundation.colors.onBackground,
        )
    }
}
