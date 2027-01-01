// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker

import android.content.Context
import android.content.res.Resources
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.libanki.sched.Counts.Queue
import com.ichi2.anki.study.BarSegment
import com.ichi2.anki.study.LegendItem
import com.ichi2.anki.study.NextCards
import com.ichi2.anki.study.QueueLegend
import com.ichi2.anki.study.SegmentedBar
import com.ichi2.anki.study.minutesUntil
import com.ichi2.anki.study.nextCardInText
import com.ichi2.anki.study.rememberMinutesUntil
import com.ichi2.anki.study.timeOfDayText
import com.ichi2.anki.ui.color
import com.ichi2.anki.ui.minutesText
import com.ichi2.anki.ui.of
import com.ichi2.anki.ui.queueCount
import com.ichi2.anki.ui.queueCountText
import com.ichi2.anki.ui.spokenCounts
import com.ichi2.anki.ui.spokenMinutesLeft
import com.ichi2.anki.ui.spokenSentences
import com.ichi2.compose.theme.LocalHayakiSignals
import com.ichi2.compose.theme.foundation
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import com.ichi2.anki.common.android.R as CommonR

/** Nothing was studied today and nothing is due: there is no day to sum up, so the list starts at the top */
internal val DeckListScreenState.showsToday: Boolean
    get() = studiedToday > 0 || dueToday > 0

/** "36 cards left" */
internal fun Resources.cardsLeftText(left: Int): String = getQuantityString(CommonR.plurals.today_cards_left, left, left)

/** "about 14 min", and from an hour up "about 2 hr, 5 min" */
internal fun Resources.aboutMinutesText(minutes: Int): String =
    if (minutes < 60) {
        getString(CommonR.string.today_minutes, minutes.coerceAtLeast(1))
    } else {
        getString(CommonR.string.today_time, minutesText(minutes))
    }

internal fun Resources.studiedTodayText(studied: Int): String = getQuantityString(CommonR.plurals.today_studied, studied, studied)

/**
 * "Next cards tomorrow at 04:00" or "Next card in 8 min". Between midnight and the start of the
 * Engine's day, that day is not tomorrow's.
 */
internal fun Context.nextCardsText(
    next: NextCards,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): String =
    when (next) {
        is NextCards.LaterToday -> nextCardInText(minutesUntil(next.atMillis, nowMillis))
        is NextCards.NextDay -> {
            val sameDate =
                Instant.ofEpochMilli(next.atMillis).atZone(zone).toLocalDate() ==
                    Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            val text = if (sameDate) CommonR.string.new_day_at else CommonR.string.today_next_tomorrow
            getString(text, timeOfDayText(next.atMillis))
        }
    }

/**
 * The strip as one sentence each for what is left, its queues and what is done:
 * "36 cards left, about 14 minutes. 12 new, 4 learning, 20 due. 9 studied."
 */
internal fun DeckListScreenState.todayDescription(
    resources: Resources,
    nextCards: String?,
): String =
    resources.spokenSentences(
        buildList {
            if (dueToday > 0) {
                val headline = listOfNotNull(resources.cardsLeftText(dueToday), minutesLeft?.let(resources::spokenMinutesLeft))
                add(headline.joinToString(resources.getString(CommonR.string.spoken_separator)))
                add(resources.spokenCounts(queuesToday))
            } else {
                add(resources.getString(CommonR.string.today_caught_up))
                nextCards?.let(::add)
            }
            if (studiedToday > 0) add(resources.studiedTodayText(studiedToday))
        },
    )

/**
 * Schedules a reload of Decks when the next learning Card becomes ready or the study day rolls
 * over. If nothing is ready yet at that moment (e.g. clock jitter around the Engine's cutoff),
 * retries once a second until the list updates.
 */
@Composable
internal fun ScheduleNextCardsRefresh(
    nextCards: NextCards?,
    dueToday: Int,
    onRefresh: () -> Unit,
) {
    val next = nextCards ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(next, dueToday, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val wait = next.atMillis - TimeManager.time.intTimeMS()
            if (wait > 0) delay(wait)
            onRefresh()
            if (dueToday == 0) {
                while (true) {
                    delay(READY_RETRY_MILLIS)
                    onRefresh()
                }
            }
        }
    }
}

/**
 * The current time for formatting [NextCards.NextDay], updating automatically at midnight so
 * "Next cards tomorrow at 04:00" turns into "New day starts at 04:00" without leaving Decks.
 */
@Composable
private fun rememberNowForNextDay(
    nextDayMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var nowMillis by remember(nextDayMillis, zone) { mutableLongStateOf(TimeManager.time.intTimeMS()) }
    LaunchedEffect(nextDayMillis, zone, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val current = TimeManager.time.intTimeMS()
            nowMillis = current
            val midnightMillis =
                Instant
                    .ofEpochMilli(nextDayMillis)
                    .atZone(zone)
                    .toLocalDate()
                    .atStartOfDay(zone)
                    .toInstant()
                    .toEpochMilli()
            val wait = midnightMillis - current
            if (wait > 0) {
                delay(wait)
                nowMillis = maxOf(TimeManager.time.intTimeMS(), midnightMillis)
            }
        }
    }
    return nowMillis
}

/**
 * Today over every Deck, above the deck list (docs/redesign/ink-and-signal.md §5.1):
 * while Cards remain, shows the count/time headline, shared [SegmentedBar], and [QueueLegend];
 * when everything is done, shows a neutral check and summary without a bar or legend, keeping
 * the same 76dp minimum height so Deck rows stay at the same vertical position.
 */
@Composable
internal fun TodayStrip(
    state: DeckListScreenState,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val foundation = MaterialTheme.foundation
    val motion = foundation.motion
    val resources = LocalResources.current
    val context = LocalContext.current
    val left = state.dueToday
    val nextCards =
        when (val next = state.nextCards.takeIf { left == 0 }) {
            is NextCards.LaterToday -> context.nextCardInText(rememberMinutesUntil(next.atMillis))
            is NextCards.NextDay -> context.nextCardsText(next, rememberNowForNextDay(next.atMillis))
            null -> null
        }
    val description = state.todayDescription(resources, nextCards)

    // When the last Cards are studied, let colored bar segments flow into studied over 300ms
    // before fading out bar + legend and fading in the all-done check in 150ms.
    var hadDueBefore by remember { mutableStateOf(left > 0) }
    var showAllDone by remember { mutableStateOf(left == 0) }
    LaunchedEffect(left, animate) {
        if (left > 0) {
            hadDueBefore = true
            showAllDone = false
        } else if (hadDueBefore && animate && motion.enabled) {
            delay(BAR_FLOW_MILLIS)
            showAllDone = true
        } else {
            showAllDone = true
        }
    }

    AnimatedContent(
        targetState = showAllDone,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = TODAY_STRIP_MIN_HEIGHT)
                .padding(horizontal = foundation.spacing.screenMargin)
                .padding(top = 4.dp, bottom = 10.dp)
                .testTag(TODAY_STRIP_TAG)
                .clearAndSetSemantics { contentDescription = description },
        transitionSpec = {
            val spec =
                if (animate && motion.enabled) {
                    fadeIn(motion.state()) togetherWith fadeOut(motion.state())
                } else {
                    EnterTransition.None togetherWith ExitTransition.None
                }
            spec using SizeTransform(clip = false) { _, _ -> snap() }
        },
        label = "today strip mode",
    ) { allDone ->
        if (allDone) {
            TodayAllDone(state = state, nextCards = nextCards)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TodayHeadline(state)
                TodayBar(state, animate)
                TodayLegend(state)
            }
        }
    }
}

/** Neutral check, "All caught up", and what was studied / when Cards come back — no bar or legend. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayAllDone(
    state: DeckListScreenState,
    nextCards: String?,
) {
    val foundation = MaterialTheme.foundation
    val resources = LocalResources.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val bodyStyle = foundation.type.body.copy(fontFeatureSettings = "tnum")
    val studied = state.studiedToday.takeIf { it > 0 }?.let(resources::studiedTodayText)
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = TODAY_STRIP_CONTENT_HEIGHT),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(CommonR.drawable.symbol_check),
                contentDescription = null,
                tint = muted,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = resources.getString(CommonR.string.today_caught_up),
                style = foundation.type.studyTitle,
                color = foundation.colors.onBackground,
            )
        }
        if (studied != null || nextCards != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (studied != null) {
                    Text(text = studied, style = bodyStyle, color = muted)
                }
                if (studied != null && nextCards != null) {
                    Text(text = "·", style = bodyStyle, color = muted)
                }
                if (nextCards != null) {
                    Text(text = nextCards, style = bodyStyle, color = muted)
                }
            }
        }
    }
}

/** "36 cards left · about 14 min": in large text the time goes to a line of its own, so neither is split */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TodayHeadline(state: DeckListScreenState) {
    val foundation = MaterialTheme.foundation
    val resources = LocalResources.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val left = state.dueToday
    val minutes = state.minutesLeft.takeIf { left > 0 }
    val style = foundation.type.rowTitle.copy(fontFeatureSettings = "tnum")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(with(LocalDensity.current) { (style.fontSize * WORD_SPACE_EMS).toDp() })) {
        Text(
            text =
                buildAnnotatedString {
                    append(if (left > 0) resources.cardsLeftText(left) else resources.getString(CommonR.string.today_caught_up))
                    if (minutes != null) withStyle(SpanStyle(color = muted, fontWeight = FontWeight.Normal)) { append(" ·") }
                },
            style = style.copy(fontWeight = FontWeight.SemiBold),
            color = foundation.colors.onBackground,
        )
        if (minutes != null) Text(resources.aboutMinutesText(minutes), style = style, color = muted)
    }
}

/**
 * The day in words, in the order of the bar: "● 9 studied ● 12 new ● 4 learning ● 20 due", using the
 * shared [QueueLegend].
 */
@Composable
internal fun TodayLegend(
    state: DeckListScreenState,
    nextCards: String? = null,
) {
    val foundation = MaterialTheme.foundation
    val resources = LocalResources.current
    val signals = LocalHayakiSignals.current
    val ink = foundation.colors.onBackground
    val style = foundation.type.body.copy(fontFeatureSettings = "tnum")
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val items =
        buildList {
            if (state.studiedToday > 0) {
                add(LegendItem(resources.studiedTodayFigure(state.studiedToday, ink), studiedColor))
            }
            if (state.dueToday > 0) {
                Queue.entries.forEach { queue ->
                    val count = state.queuesToday.of(queue)
                    val color = queue.color(signals)
                    val text =
                        if (count > 0) {
                            resources.queueCountText(queue, count, ink, FontWeight.Medium)
                        } else {
                            AnnotatedString(resources.queueCount(queue, 0))
                        }
                    add(LegendItem(text, color, isZero = count == 0))
                }
            }
        }
    QueueLegend(
        items = items,
        leading = nextCards?.let { { Text(it, style = style, color = muted) } },
    )
}

/** [studiedTodayText] with its number in [ink], as [queueCountText] does for a queue */
private fun Resources.studiedTodayFigure(
    studied: Int,
    ink: Color,
): AnnotatedString {
    val text = studiedTodayText(studied)
    // a language may write one as a word
    val number = FIGURE.find(text)?.range ?: return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        addStyle(SpanStyle(color = ink, fontWeight = FontWeight.Medium), number.first, number.last + 1)
    }
}

/** What was studied, in the bar and beside its count */
private val studiedColor: Color
    @Composable get() =
        MaterialTheme.foundation.colors.onBackgroundMuted
            .copy(alpha = STUDIED_ALPHA)

/**
 * The day as one bar: what was studied, in muted ink, then the New, Learning and Due Cards left.
 * Uses the shared [SegmentedBar].
 */
@Composable
private fun TodayBar(
    state: DeckListScreenState,
    animate: Boolean,
) {
    val signals = LocalHayakiSignals.current
    val studiedCount = if (state.dueToday == 0) state.studiedToday.coerceAtLeast(1) else state.studiedToday
    val segments =
        listOf(BarSegment(studiedCount, studiedColor)) +
            Queue.entries.map { BarSegment(state.queuesToday.of(it), it.color(signals)) }
    SegmentedBar(segments = segments, animateShares = animate)
}

/** Marks the Today strip, apart from the Decks' own counts */
internal const val TODAY_STRIP_TAG = "today_strip"

/** Minimum height of the Today strip at 100% text so Deck rows do not shift between studying and all-done */
private val TODAY_STRIP_MIN_HEIGHT = 76.dp
private val TODAY_STRIP_CONTENT_HEIGHT = 62.dp

/** The studied part of the bar: muted ink, faint enough to stay behind the signal colours */
private const val STUDIED_ALPHA = 0.4f

/** The space between two words, as part of the text size */
private const val WORD_SPACE_EMS = 0.25f

/** The number in a text, in the digits of any language */
private val FIGURE = Regex("""\p{Nd}+""")

/** How long colored segments flow into studied before all-done fades in */
private const val BAR_FLOW_MILLIS = 300L

/** Retry delay if the Engine still reports nothing ready right at the scheduled timestamp */
private const val READY_RETRY_MILLIS = 1_000L
