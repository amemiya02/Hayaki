// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import android.content.res.Resources
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.R
import com.ichi2.anki.browser.flag
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.anki.libanki.sched.Counts.Queue
import com.ichi2.anki.ui.color
import com.ichi2.anki.ui.formatCount
import com.ichi2.anki.ui.minutesText
import com.ichi2.anki.ui.queueCountText
import com.ichi2.anki.ui.queueWord
import com.ichi2.anki.ui.spokenCounts
import com.ichi2.anki.ui.spokenMinutesLeft
import com.ichi2.anki.ui.spokenSentences
import com.ichi2.compose.theme.HayakiSignals
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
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

/**
 * The text of the study bar (docs/redesign/ink-and-signal.md §5.4): the Card's [marks], the Deck's name and the remaining
 * time, above the remaining counts with their words. The back button, undo and the menu sit either side of it.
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
    val nameNeeds = deckNameMinWidth(state.deckPath.lastOrNull().orEmpty())
    val besideName = with(LocalDensity.current) { (TITLES_PADDING.roundToPx() + MARK_SIZE.roundToPx() + MARK_SPACING.roundToPx()) * 2 }
    val host = LocalView.current.parent as? View
    LaunchedEffect(host, nameNeeds, besideName) { host?.minimumWidth = besideName + nameNeeds }
    Column(
        modifier =
            modifier
                .heightIn(min = MaterialTheme.foundation.spacing.touchTarget)
                .noticeTarget(notice, onUndo)
                .padding(TITLES_PADDING),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        // without a title the marks go before the counts: they never add a line, which would move the Card
        val hasTitle = state.deckPath.isNotEmpty() || state.minutesLeft != null
        if (hasTitle) StudyBarTitle(state, marks, nameNeeds)
        NoticeSlot(notice) { shown ->
            when (shown) {
                is StudyBarNotice.Rated -> UndoFeedbackChip(shown)
                is StudyBarNotice.Message -> StudyBarMessage(shown)
                null ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!hasTitle) CardMarkIcons(marks)
                        if (state.counts != null) {
                            StudyBarCounts(state.counts, state.minutesLeft)
                        } else {
                            StudyBarCountsPlaceholder()
                        }
                    }
            }
        }
    }
}

/** Reserves the counts/chip line height when remaining counts are hidden so the Card does not jump. */
@Composable
private fun StudyBarCountsPlaceholder() {
    Spacer(Modifier.height(maxOf(lineHeight(MaterialTheme.foundation.type.studyCount), 16.dp) + 4.dp))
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

/** The Flag in its own colour and the mark in muted ink, for the row they are in */
@Composable
private fun CardMarkIcons(marks: CardMarks) {
    val colors = MaterialTheme.foundation.colors
    if (marks.flag != null) {
        Icon(
            painter = painterResource(R.drawable.symbol_flag),
            contentDescription = marks.flagName,
            tint = colors.flag(marks.flag),
            modifier = Modifier.size(MARK_SIZE),
        )
    }
    if (marks.isMarked) {
        Icon(
            painter = painterResource(R.drawable.symbol_star),
            contentDescription = stringResource(R.string.browse_state_marked),
            tint = colors.onBackgroundMuted,
            modifier = Modifier.size(MARK_SIZE),
        )
    }
}

/**
 * "N3 語彙 · 9 min", after the Card's [marks]. A screen reader hears the marks and the Deck's whole path, and the
 * time with the counts ([studyCountsDescription]) unless the counts are hidden. The time is left out where the Deck's
 * name would have less than [nameNeeds].
 */
@Composable
private fun StudyBarTitle(
    state: StudyBarState,
    marks: CardMarks,
    nameNeeds: Int,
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
    val name = state.deckPath.lastOrNull().orEmpty()
    val nameStyle = foundation.type.studyTitle
    val time =
        minutes
            ?.takeIf { density.fontScale < NO_TIME_FONT_SCALE }
            ?.let { " · " + resources.minutesText(it.coerceAtLeast(1)) }
    val timeStyle = foundation.type.lead.copy(fontFeatureSettings = "tnum")
    val measurer = rememberTextMeasurer()
    val timeWidth = remember(time, timeStyle, measurer) { time?.let { measurer.widthOf(it, timeStyle) } ?: 0 }
    Row(
        modifier =
            Modifier
                // two scripts on one baseline take more than one line's height, and the bar never changes its own
                .height(lineHeight(nameStyle))
                .clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(MARK_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CardMarkIcons(marks)
        BoxWithConstraints {
            val timeFits = constraints.maxWidth - timeWidth >= nameNeeds
            Row {
                Text(
                    text = name,
                    style = nameStyle,
                    color = foundation.colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                )
                if (time != null && timeFits) {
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
 * and leaves over [StudyBarNotices.CHIP_EXIT]. With Remove animations, it simply appears and goes.
 */
@Composable
private fun NoticeSlot(
    notice: StudyBarNotice?,
    content: @Composable (StudyBarNotice?) -> Unit,
) {
    val context = LocalContext.current
    val animate = remember(context) { Animations.areAnimationsEnabled(context) }
    AnimatedContent(
        targetState = notice,
        transitionSpec = {
            val transform =
                when {
                    !animate -> EnterTransition.None togetherWith ExitTransition.None
                    targetState != null -> {
                        val enter = tween<Float>(StudyBarNotices.CHIP_ENTER.inWholeMilliseconds.toInt())
                        (fadeIn(enter) + scaleIn(enter, initialScale = 0.9f)) togetherWith fadeOut(enter)
                    }
                    else -> {
                        val exit = tween<Float>(StudyBarNotices.CHIP_EXIT.inWholeMilliseconds.toInt())
                        fadeIn(exit) togetherWith (fadeOut(exit) + scaleOut(exit, targetScale = 0.9f))
                    }
                }
            // the chip is as tall as the counts line: never animate the bar's size, which would move the Card
            transform using SizeTransform(clip = false) { _, _ -> snap() }
        },
        contentAlignment = Alignment.CenterStart,
        label = "study bar notice",
    ) { shown -> content(shown) }
}

/**
 * "↶ Good · 3d" on the Rating's opaque tint: the arrow and the interval in the muted ink, the
 * Rating's name in its signal colour. It is as tall as the counts line it replaces. The bar's
 * centre around it is the button and speaks for it.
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
                .clip(RoundedCornerShape(8.dp))
                .background(tint)
                .padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.symbol_undo),
            contentDescription = null,
            tint = muted,
            modifier = Modifier.size(16.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text = ratingName(feedback.rating), style = style, color = signal, maxLines = 1)
            val intervalStyle = style.copy(fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum")
            Text(text = "·", style = intervalStyle, color = muted)
            Text(
                text = feedback.interval,
                // the interval takes the direction of its own text, so `<10m` reads the same in Arabic
                style = intervalStyle.copy(textDirection = TextDirection.Content),
                color = muted,
                maxLines = 1,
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
 * "8 new · 1 learning · 12 due": the numbers in their signal colours, zeros and the words in muted ink, the
 * queue of the current Card underlined. Where that does not fit on one line, the words give way and
 * the numbers stay.
 */
@Composable
private fun StudyBarCounts(
    counts: StudyCounts,
    minutesLeft: Int?,
) {
    val foundation = MaterialTheme.foundation
    val resources = LocalResources.current
    val signals = LocalHayakiSignals.current
    val muted = foundation.colors.onBackgroundMuted
    val measurer = rememberTextMeasurer()
    val style = foundation.type.body.copy(fontFeatureSettings = "tnum")
    val description = resources.studyCountsDescription(counts, minutesLeft)
    BoxWithConstraints(Modifier.clearAndSetSemantics { contentDescription = description }) {
        val withWords = resources.studyCountsText(counts, signals, muted, words = true)
        val fits = measurer.measure(withWords, style, softWrap = false, maxLines = 1).size.width <= constraints.maxWidth
        Text(
            text = if (fits) withWords else resources.studyCountsText(counts, signals, muted, words = false),
            style = style,
            color = muted,
            maxLines = 1,
            softWrap = false,
            // as tall as the Undo chip that takes its place
            modifier = Modifier.padding(vertical = 2.dp),
        )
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
            val color = if (count == 0) muted else queue.color(signals)
            val weight = if (count == 0) FontWeight.Normal else FontWeight.SemiBold
            val text =
                if (words) {
                    queueCountText(queue, count, color, weight)
                } else {
                    AnnotatedString(formatCount(count), SpanStyle(color = color, fontWeight = weight))
                }
            val current = if (counts.activeQueue == queue) TextDecoration.Underline else TextDecoration.None
            withStyle(SpanStyle(textDecoration = current)) { append(text) }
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
            getString(CommonR.string.study_bar_current_queue, queueWord(counts.activeQueue)),
            minutesLeft?.let(::spokenMinutesLeft),
        )
    return spokenSentences(listOf(facts.joinToString(getString(CommonR.string.spoken_separator))))
}

/** How much of the session is studied: a thin line on the hairline under the study bar, gliding forward. */
@Composable
fun StudyProgress(
    progress: Float?,
    modifier: Modifier = Modifier,
) {
    if (progress == null) return
    val context = LocalContext.current
    val animateProgress = remember(context) { Animations.areAnimationsEnabled(context) }
    val target = progress.coerceIn(0f, 1f)
    val animation =
        if (animateProgress) {
            animateFloatAsState(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 360f),
                label = "study progress",
            )
        } else {
            null
        }
    LinearProgressIndicator(
        progress = { animation?.value ?: target },
        modifier =
            modifier
                .fillMaxWidth()
                .height(2.dp),
        // the session's progress is a status, so it is neutral: the accent marks only actions (docs/redesign/ink-and-signal.md §4.1 rule 2)
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        trackColor = MaterialTheme.colorScheme.outlineVariant,
        strokeCap = StrokeCap.Butt,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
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
