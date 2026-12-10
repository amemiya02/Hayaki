// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.libanki.sched.Counts.Queue
import com.ichi2.anki.ui.color
import com.ichi2.anki.ui.label
import com.ichi2.anki.utils.remainingTime
import com.ichi2.compose.theme.foundation
import com.ichi2.anki.common.android.R as CommonR

/** Separates the levels of a Deck path; mirrored in right-to-left text. */
private const val DECK_PATH_SEPARATOR = " › "
private const val DECK_PATH_LINES = 3

/**
 * The text of the study bar: the Deck path above the remaining counts and the time-remaining
 * estimate. The back button, undo and the menu sit either side of it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudyBarTitles(
    state: StudyBarState,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    Column(
        modifier = modifier.padding(horizontal = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (state.deckPath.isNotEmpty()) {
            DeckPath(state.deckPath)
        }
        if (state.counts == null && state.minutesLeft == null) return@Column
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            state.counts?.let { StudyBarCounts(it) }
            state.minutesLeft?.let { minutes ->
                Text(
                    text = remainingTime(LocalContext.current, minutes * 60L),
                    style = foundation.type.caption,
                    color = foundation.colors.onBackgroundMuted,
                )
            }
        }
    }
}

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

/** New, learning and due counts; the queue the current Card comes from sits on a tint of its colour. */
@Composable
private fun StudyBarCounts(counts: StudyCounts) {
    val colors = MaterialTheme.foundation.colors
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Queue.entries.forEach { queue ->
            val count =
                when (queue) {
                    Queue.NEW -> counts.newCount
                    Queue.LRN -> counts.learnCount
                    Queue.REV -> counts.reviewCount
                }
            StudyBarCount(count, queue.label(), queue.color(colors), isActive = counts.activeQueue == queue)
        }
    }
}

@Composable
private fun StudyBarCount(
    count: Int,
    label: String,
    color: Color,
    isActive: Boolean,
) {
    val foundation = MaterialTheme.foundation
    val context = LocalContext.current
    val animate = remember(context) { Animations.areAnimationsEnabled(context) }
    val isZero = count == 0
    val description = stringResource(CommonR.string.deck_list_count_description, label, count)
    val targetBg = if (isActive) color.copy(alpha = ACTIVE_TINT) else Color.Transparent
    val bgColor =
        if (animate) {
            animateColorAsState(targetValue = targetBg, animationSpec = tween(durationMillis = 120), label = "active queue tint").value
        } else {
            targetBg
        }
    Text(
        text = count.toString(),
        style =
            foundation.type.studyCount.copy(
                fontWeight = if (isZero) FontWeight.Normal else foundation.type.studyCount.fontWeight,
            ),
        color = if (isZero) foundation.colors.onBackgroundMuted else color,
        modifier =
            Modifier
                .clip(CircleShape)
                .background(bgColor)
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .semantics { contentDescription = description },
    )
}

/** The tint behind the active queue's count: its own colour, faint enough that the count reads as AA */
private const val ACTIVE_TINT = 0.12f

/** Material 3's linear progress under the study bar, gliding forward as Cards leave the session. */
@Composable
fun StudyProgress(
    progress: Float?,
    modifier: Modifier = Modifier,
) {
    if (progress == null) return
    val foundation = MaterialTheme.foundation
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
                .padding(horizontal = foundation.spacing.studyMargin)
                .height(3.5.dp),
        color = foundation.colors.progressFill,
        trackColor = foundation.colors.progressTrack,
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** Long enough to read as movement, short enough to finish before the next answer */
private const val PROGRESS_MILLIS = 300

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
